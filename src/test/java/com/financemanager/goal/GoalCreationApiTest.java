package com.financemanager.goal;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The backend creates a goal's starting balance itself, exactly once. "Today" is 2026-06-15. */
class GoalCreationApiTest extends AbstractApiTest {

	private static String goal(String target, String current) {
		return "{\"name\":\"Laptop\",\"targetAmount\":" + target + (current == null ? "" : ",\"currentAmount\":" + current)
				+ ",\"targetDate\":\"2026-12-31\",\"category\":\"ELECTRONICS\",\"priority\":\"HIGH\"}";
	}

	@Test
	void startingBalanceBecomesExactlyOneEntryDatedToday() throws Exception {
		String token = registerAndGetToken("a@example.com");

		String id = idOf(send(post("/api/goals"), token, goal("1000", "250.50"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.currentAmount").value(250.5))
				.andExpect(jsonPath("$.status").value("ACTIVE")));

		assertThat(entries.values()).hasSize(1).first().satisfies(e -> {
			assertThat(e.getRequestId()).isEqualTo("initial:" + id);
			assertThat(e.getType()).isEqualTo(ContributionType.CONTRIBUTION);
			assertThat(e.getAmount()).isEqualByComparingTo("250.50");
			assertThat(e.getDate()).isEqualTo(LocalDate.of(2026, 6, 15));
			assertThat(e.getAccountId()).isNull();
			assertThat(e.getNotes()).isEqualTo("Starting balance");
		});
		send(get("/api/goals/contributions"), token, null).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void noStartingBalanceMeansNoEntry() throws Exception {
		String token = registerAndGetToken("a@example.com");
		send(post("/api/goals"), token, goal("1000", null)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.currentAmount").value(0.0));
		send(post("/api/goals"), token, goal("1000", "0")).andExpect(status().isCreated());
		assertThat(entries).isEmpty();
	}

	@Test
	void editingAGoalNeverAddsAStartingBalance() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = idOf(send(post("/api/goals"), token, goal("1000", "100")));

		send(put("/api/goals/" + id), token, goal("2000", "900")).andExpect(status().isOk())
				.andExpect(jsonPath("$.currentAmount").value(100.0));
		assertThat(entries).hasSize(1);
	}

	@Test
	void aClientCannotAddASecondStartingBalance() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = idOf(send(post("/api/goals"), token, goal("1000", "100")));

		send(post("/api/goals/" + id + "/contributions"), token,
				"{\"type\":\"CONTRIBUTION\",\"amount\":100,\"date\":\"2026-06-15\",\"requestId\":\"initial:" + id + "\"}")
				.andExpect(status().isConflict());
		assertThat(entries).hasSize(1);
		send(get("/api/goals/" + id), token, null).andExpect(jsonPath("$.currentAmount").value(100.0));
	}

	@Test
	void aStartingBalanceReachingTheTargetCompletesTheGoalImmediately() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/goals"), token, goal("500", "500")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.completedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.progressPercent").value(100.0));
		assertThat(entries).hasSize(1);
	}

	@Test
	void invalidStartingBalanceStoresNothing() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/goals"), token, goal("500", "500.01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Saved amount cannot exceed the target"));
		send(post("/api/goals"), token, goal("500", "-1")).andExpect(status().isBadRequest());
		assertThat(goals).isEmpty();
		assertThat(entries).isEmpty();
	}

	@Test
	void aGoalIsNotLeftBehindWithoutItsStartingBalance() throws Exception {
		String token = registerAndGetToken("a@example.com");
		doAnswer(inv -> {
			throw new IllegalStateException("database unavailable");
		}).when(contributionRepository).save(any(GoalContribution.class));

		send(post("/api/goals"), token, goal("1000", "100")).andExpect(status().isInternalServerError());
		assertThat(goals).isEmpty();
		assertThat(entries).isEmpty();
	}
}
