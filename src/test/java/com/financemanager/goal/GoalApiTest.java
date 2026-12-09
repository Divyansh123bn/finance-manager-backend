package com.financemanager.goal;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Today" in these tests is 2026-06-15 (see TestClockConfig). */
class GoalApiTest extends AbstractApiTest {

	private static String goal(String target, String current, String accountId) {
		return "{\"name\":\"Laptop\",\"description\":\"New\",\"targetAmount\":" + target
				+ (current == null ? "" : ",\"currentAmount\":" + current)
				+ ",\"targetDate\":\"2026-12-31\",\"category\":\"ELECTRONICS\",\"priority\":\"HIGH\""
				+ (accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"") + "}";
	}

	private static String entry(String type, String amount, String date, String accountId, String requestId) {
		return "{\"type\":\"" + type + "\",\"amount\":" + amount + ",\"date\":\"" + date + "\",\"notes\":\"n\""
				+ (accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"")
				+ (requestId == null ? "" : ",\"requestId\":\"" + requestId + "\"") + "}";
	}

	private String createGoal(String token, String target) throws Exception {
		return idOf(send(post("/api/goals"), token, goal(target, null, null)).andExpect(status().isCreated()));
	}

	@Test
	void crudLifecycleWithDerivedProgress() throws Exception {
		String token = registerAndGetToken("a@example.com");

		String id = idOf(send(post("/api/goals"), token, goal("1000", "200", null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.currentAmount").value(200.0))
				.andExpect(jsonPath("$.remainingAmount").value(800.0))
				.andExpect(jsonPath("$.progressPercent").value(20.0))
				.andExpect(jsonPath("$.targetDate").value("2026-12-31"))
				.andExpect(jsonPath("$.userId").doesNotExist()));
		assertThat(entries.values()).hasSize(1).first()
				.satisfies(e -> assertThat(e.getNotes()).isEqualTo("Starting balance"));

		send(get("/api/goals"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/goals/" + id), token, null).andExpect(jsonPath("$.name").value("Laptop"));
		send(put("/api/goals/" + id), token, goal("2000", null, null).replace("Laptop", "Gaming laptop"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Gaming laptop"))
				.andExpect(jsonPath("$.currentAmount").value(200.0))
				.andExpect(jsonPath("$.progressPercent").value(10.0));
		send(delete("/api/goals/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/goals/" + id), token, null).andExpect(status().isNotFound());
		assertThat(entries).isEmpty();
	}

	@Test
	void contributionsAndWithdrawalsUpdateProgress() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "1000");

		send(post("/api/goals/" + id + "/contributions"), token, entry("CONTRIBUTION", "300.50", "2026-06-01", null, null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.type").value("CONTRIBUTION"))
				.andExpect(jsonPath("$.goalId").value(id));
		send(post("/api/goals/" + id + "/contributions"), token, entry("WITHDRAWAL", "100.25", "2026-06-02", null, null))
				.andExpect(status().isCreated());

		send(get("/api/goals/" + id), token, null)
				.andExpect(jsonPath("$.currentAmount").value(200.25))
				.andExpect(jsonPath("$.remainingAmount").value(799.75))
				.andExpect(jsonPath("$.progressPercent").value(20.03));
		send(get("/api/goals/" + id + "/contributions"), token, null)
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].type").value("WITHDRAWAL"));
	}

	@Test
	void rejectsInvalidContributionsAndWithdrawals() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "1000");
		String path = "/api/goals/" + id + "/contributions";

		send(post(path), token, entry("WITHDRAWAL", "10", "2026-06-01", null, null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The withdrawal on 2026-06-01 would exceed the amount saved at that time"));
		send(post(path), token, entry("CONTRIBUTION", "0", "2026-06-01", null, null))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.amount").exists());
		send(post(path), token, entry("CONTRIBUTION", "-5", "2026-06-01", null, null)).andExpect(status().isBadRequest());
		send(post(path), token, entry("CONTRIBUTION", "10", "2026-06-16", null, null))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Date cannot be in the future"));
		send(post(path), token, "{\"type\":\"SIDEWAYS\",\"amount\":5,\"date\":\"2026-06-01\"}")
				.andExpect(status().isBadRequest());

		send(post(path), token, entry("CONTRIBUTION", "100", "2026-06-15", null, null)).andExpect(status().isCreated());
		// A withdrawal dated before the contribution would have been negative at that time.
		send(post(path), token, entry("WITHDRAWAL", "50", "2026-06-14", null, null)).andExpect(status().isBadRequest());
		send(post(path), token, entry("WITHDRAWAL", "100.01", "2026-06-15", null, null)).andExpect(status().isBadRequest());
		send(post(path), token, entry("WITHDRAWAL", "100", "2026-06-15", null, null)).andExpect(status().isCreated());
		assertThat(entries).hasSize(2);
	}

	@Test
	void reachingTheTargetCompletesTheGoalAndBlocksFurtherContributions() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "500");
		String path = "/api/goals/" + id + "/contributions";

		send(post(path), token, entry("CONTRIBUTION", "500", "2026-06-15", null, null)).andExpect(status().isCreated());
		send(get("/api/goals/" + id), token, null)
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.completedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.remainingAmount").value(0.0))
				.andExpect(jsonPath("$.progressPercent").value(100.0));
		send(post(path), token, entry("CONTRIBUTION", "1", "2026-06-15", null, null)).andExpect(status().isConflict());
		send(post(path), token, entry("WITHDRAWAL", "100", "2026-06-15", null, null)).andExpect(status().isCreated());
	}

	@Test
	void statusTransitions() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "500");
		String path = "/api/goals/" + id + "/status";

		send(put(path), token, "{\"status\":\"ACTIVE\"}").andExpect(status().isConflict());
		send(put(path), token, "{\"status\":\"PAUSED\"}").andExpect(jsonPath("$.status").value("PAUSED"));
		send(post("/api/goals/" + id + "/contributions"), token, entry("CONTRIBUTION", "10", "2026-06-15", null, null))
				.andExpect(status().isConflict());
		send(put(path), token, "{\"status\":\"COMPLETED\"}")
				.andExpect(jsonPath("$.status").value("COMPLETED")).andExpect(jsonPath("$.completedDate").value("2026-06-15"));
		send(put(path), token, "{\"status\":\"PAUSED\"}").andExpect(status().isConflict());
		send(put(path), token, "{\"status\":\"ACTIVE\"}")
				.andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.completedDate").doesNotExist());
		send(put(path), token, "{}").andExpect(status().isBadRequest());
	}

	@Test
	void repeatedRequestIdIsRecordedOnce() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "1000");
		String path = "/api/goals/" + id + "/contributions";

		send(post(path), token, entry("CONTRIBUTION", "100", "2026-06-15", null, "req-1")).andExpect(status().isCreated());
		send(post(path), token, entry("CONTRIBUTION", "100", "2026-06-15", null, "req-1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This contribution was already recorded"));
		assertThat(entries).hasSize(1);
		send(get("/api/goals/" + id), token, null).andExpect(jsonPath("$.currentAmount").value(100.0));
	}

	@Test
	void removingAnEntryCannotLeaveALaterWithdrawalUncovered() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = createGoal(token, "1000");
		String path = "/api/goals/" + id + "/contributions";
		String contribution = idOf(send(post(path), token, entry("CONTRIBUTION", "100", "2026-06-10", null, null)));
		String withdrawal = idOf(send(post(path), token, entry("WITHDRAWAL", "60", "2026-06-12", null, null)));

		send(delete(path + "/" + contribution), token, null).andExpect(status().isBadRequest());
		send(delete(path + "/" + withdrawal), token, null).andExpect(status().isNoContent());
		send(delete(path + "/" + contribution), token, null).andExpect(status().isNoContent());
		send(delete(path + "/" + contribution), token, null).andExpect(status().isNotFound());
		assertThat(entries).isEmpty();
	}

	@Test
	void linkedAccountIsNeverOverdrawn() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Savings", "1000");
		String id = idOf(send(post("/api/goals"), token, goal("5000", null, account)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.accountId").value(account)));
		String path = "/api/goals/" + id + "/contributions";

		send(post(path), token, entry("CONTRIBUTION", "600", "2026-06-15", account, null)).andExpect(status().isCreated());
		send(post(path), token, entry("CONTRIBUTION", "600", "2026-06-15", account, null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Savings does not have enough balance for this change"));
		send(post(path), token, entry("CONTRIBUTION", "400", "2026-06-15", account, null)).andExpect(status().isCreated());

		String withdrawal = idOf(send(post(path), token, entry("WITHDRAWAL", "300", "2026-06-15", account, null)));
		send(post(path), token, entry("CONTRIBUTION", "400", "2026-06-15", account, null)).andExpect(status().isBadRequest());
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "cat-x", "2026-06-15", "300"));
		// Removing the withdrawal would take 300 back out of an account that now holds nothing.
		send(delete(path + "/" + withdrawal), token, null).andExpect(status().isBadRequest());

		send(delete("/api/accounts/" + account), token, null).andExpect(status().isConflict());
		assertThat(entries).hasSize(3);
		// Deleting the goal returns the net 700 to the account, so it is allowed.
		send(delete("/api/goals/" + id), token, null).andExpect(status().isNoContent());
		assertThat(entries).isEmpty();
	}

	@Test
	void validationFailures() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/goals"), token, "{\"name\":\"\",\"targetAmount\":0,\"currentAmount\":-1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.targetAmount").exists())
				.andExpect(jsonPath("$.data.currentAmount").exists())
				.andExpect(jsonPath("$.data.targetDate").exists())
				.andExpect(jsonPath("$.data.category").exists())
				.andExpect(jsonPath("$.data.priority").exists());
		send(post("/api/goals"), token, goal("100", "150", null))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Saved amount cannot exceed the target"));
		send(post("/api/goals"), token, goal("100", null, null).replace("2026-12-31", "2026-06-15"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Target date must be in the future"));
		send(post("/api/goals"), token, goal("100", null, "missing-account")).andExpect(status().isNotFound());
	}

	@Test
	void usersCannotAccessEachOthersGoalsOrEntries() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = newAccount(alice, "Alice account");
		String id = createGoal(alice, "1000");
		String path = "/api/goals/" + id + "/contributions";
		String entryId = idOf(send(post(path), alice, entry("CONTRIBUTION", "100", "2026-06-15", null, null)));

		send(post("/api/goals"), bob, goal("100", null, aliceAccount)).andExpect(status().isNotFound());
		send(get("/api/goals"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/goals/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/goals/" + id), bob, goal("1", null, null)).andExpect(status().isNotFound());
		send(delete("/api/goals/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/goals/" + id + "/status"), bob, "{\"status\":\"PAUSED\"}").andExpect(status().isNotFound());
		send(get(path), bob, null).andExpect(status().isNotFound());
		send(post(path), bob, entry("CONTRIBUTION", "5", "2026-06-15", null, null)).andExpect(status().isNotFound());
		send(delete(path + "/" + entryId), bob, null).andExpect(status().isNotFound());

		assertThat(entries).hasSize(1);
		send(get("/api/goals/" + id), alice, null).andExpect(jsonPath("$.currentAmount").value(100.0));
	}
}
