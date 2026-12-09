package com.financemanager.recurring;

import com.financemanager.AbstractApiTest;
import com.financemanager.TestClockConfig;
import com.financemanager.transaction.Transaction;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Backend-owned generation: what is already due is generated as soon as a rule is created, edited or resumed (as the
 * frontend used to do after every change), and the scheduler keeps generating the rest. "Today" is 2026-06-15.
 */
class RecurringWorkflowApiTest extends AbstractApiTest {

	private static String rule(String accountId, String frequency, String start, String end) {
		return "{\"type\":\"EXPENSE\",\"title\":\"Rent\",\"amount\":500,\"categoryId\":\"cat-rent\",\"accountId\":\""
				+ accountId + "\",\"frequency\":\"" + frequency + "\",\"startDate\":\"" + start + "\""
				+ (end == null ? "" : ",\"endDate\":\"" + end + "\"") + "}";
	}

	private List<Transaction> generated() {
		return transactions.values().stream().filter(t -> t.getSourceKey() != null)
				.sorted((a, b) -> a.getDate().compareTo(b.getDate())).toList();
	}

	@Test
	void creatingARuleGeneratesWhatIsAlreadyDueExactlyOnce() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");

		String id = idOf(send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-04-15", null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lastGeneratedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-15"))
				.andExpect(jsonPath("$.status").value("ACTIVE")));

		assertThat(generated()).extracting(t -> t.getDate().toString())
				.containsExactly("2026-04-15", "2026-05-15", "2026-06-15");
		assertThat(generated()).allSatisfy(t -> assertThat(t.getSourceKey()).startsWith("recurring:" + id + ":"));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		assertThat(generated()).hasSize(3);
	}

	@Test
	void aFutureRuleGeneratesNothingUntilItsDate() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-06-16", null))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.nextDueDate").value("2026-06-16"));
		assertThat(generated()).isEmpty();

		clock.setDate(LocalDate.of(2026, 6, 16));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(1));
	}

	@Test
	void editingARuleGeneratesNewlyDueOccurrencesWithoutRepeatingOldOnes() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		clock.setDate(LocalDate.of(2026, 1, 1));
		String id = idOf(send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-05-15", "2026-06-01")));
		clock.setDate(TestClockConfig.TODAY);
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(1));
		send(post("/api/recurring/" + id + "/pause"), token, null).andExpect(status().isConflict());

		// Editing the amount keeps the schedule position; nothing is repeated.
		send(put("/api/recurring/" + id), token, rule(account, "MONTHLY", "2026-05-15", "2026-06-01").replace("\"amount\":500", "\"amount\":700"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
		assertThat(generated()).hasSize(1);

		// Removing the end date reopens the rule and the occurrence that is now due is generated once.
		send(put("/api/recurring/" + id), token, rule(account, "MONTHLY", "2026-05-15", null))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.lastGeneratedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-15"));
		assertThat(generated()).extracting(t -> t.getDate().toString()).containsExactly("2026-05-15", "2026-06-15");
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
	}

	@Test
	void pauseStopsGenerationAndResumeContinuesFromTodayOnward() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		clock.setDate(LocalDate.of(2026, 1, 1));
		String id = idOf(send(post("/api/recurring"), token, rule(account, "WEEKLY", "2026-06-01", null)));
		clock.setDate(LocalDate.of(2026, 6, 9));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(2));

		send(post("/api/recurring/" + id + "/pause"), token, null)
				.andExpect(jsonPath("$.status").value("PAUSED")).andExpect(jsonPath("$.nextDueDate").value("2026-06-15"));
		clock.setDate(TestClockConfig.TODAY);
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		// Editing a paused rule keeps it paused and generates nothing.
		send(put("/api/recurring/" + id), token, rule(account, "WEEKLY", "2026-06-01", null).replace("\"amount\":500", "\"amount\":600"))
				.andExpect(jsonPath("$.status").value("PAUSED"));
		assertThat(generated()).hasSize(2);

		// Missed occurrences are skipped; the one due today is generated right away on resume.
		send(post("/api/recurring/" + id + "/resume"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.lastGeneratedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-06-22"));
		assertThat(generated()).extracting(t -> t.getDate().toString())
				.containsExactly("2026-06-01", "2026-06-08", "2026-06-15");
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
	}

	@Test
	void aDuplicateKeyDuringImmediateGenerationIsTreatedAsAlreadyGenerated() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		when(transactionRepository.save(any(Transaction.class))).thenThrow(new DuplicateKeyException("dup"));

		send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-06-15", null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lastGeneratedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-15"));
		assertThat(generated()).isEmpty();
	}

	@Test
	void aGenerationFailureDoesNotFailTheRequestAndTheSchedulerRetries() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		doAnswer(inv -> {
			throw new IllegalStateException("database unavailable");
		}).when(transactionRepository).save(any(Transaction.class));

		String id = idOf(send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-06-15", null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.nextDueDate").value("2026-06-15"))
				.andExpect(jsonPath("$.lastGeneratedDate").doesNotExist()));
		assertThat(recurring.get(id).getNextDueDate()).isEqualTo(LocalDate.of(2026, 6, 15));
	}
}
