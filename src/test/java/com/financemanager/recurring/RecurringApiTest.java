package com.financemanager.recurring;

import com.financemanager.AbstractApiTest;
import com.financemanager.TestClockConfig;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecurringApiTest extends AbstractApiTest {

	@Autowired
	private RecurringService recurringService;

	private static String rule(String accountId, String frequency, String start, String end) {
		return "{\"type\":\"EXPENSE\",\"title\":\"Rent\",\"description\":\"Flat\",\"amount\":500.50,"
				+ "\"categoryId\":\"cat-rent\",\"accountId\":\"" + accountId + "\",\"frequency\":\"" + frequency
				+ "\",\"startDate\":\"" + start + "\"" + (end == null ? "" : ",\"endDate\":\"" + end + "\"") + "}";
	}

	/** Creates a rule while "today" is earlier, so its occurrences become due later (creating generates what is already due). */
	private String createInThePast(String token, String json) throws Exception {
		clock.setDate(LocalDate.of(2026, 1, 1));
		try {
			return idOf(send(post("/api/recurring"), token, json).andExpect(status().isCreated()));
		} finally {
			clock.setDate(TestClockConfig.TODAY);
		}
	}

	private List<Transaction> generated() {
		return transactions.values().stream().filter(t -> t.getSourceKey() != null)
				.sorted((a, b) -> a.getDate().compareTo(b.getDate())).toList();
	}

	@Test
	void crudLifecycle() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");

		String id = idOf(send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-07-01", null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-01"))
				.andExpect(jsonPath("$.frequency").value("MONTHLY"))
				.andExpect(jsonPath("$.userId").doesNotExist()));

		send(get("/api/recurring"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/recurring/" + id), token, null).andExpect(jsonPath("$.title").value("Rent"));
		send(put("/api/recurring/" + id), token, rule(account, "WEEKLY", "2026-08-01", null))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.frequency").value("WEEKLY"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-08-01"));
		send(delete("/api/recurring/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/recurring/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void supportsAllFrequenciesAndIncome() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		for (String frequency : List.of("DAILY", "WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY")) {
			send(post("/api/recurring"), token, rule(account, frequency, "2026-07-01", null).replace("EXPENSE", "INCOME").replace("cat-rent", "cat-salary"))
					.andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("INCOME"));
		}
	}

	@Test
	void generatesDueTransactionsForTheOwnerAndAccount() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = createInThePast(token, rule(account, "MONTHLY", "2026-04-15", null));
		String userId = recurring.get(id).getUserId();

		send(post("/api/recurring/process"), token, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.created").value(3));

		assertThat(generated()).extracting(t -> t.getDate().toString())
				.containsExactly("2026-04-15", "2026-05-15", "2026-06-15");
		assertThat(generated()).allSatisfy(t -> {
			assertThat(t.getUserId()).isEqualTo(userId);
			assertThat(t.getAccountId()).isEqualTo(account);
			assertThat(t.getType()).isEqualTo(TransactionType.EXPENSE);
			assertThat(t.getAmount()).isEqualByComparingTo("500.50");
			assertThat(t.getSourceKey()).startsWith("recurring:" + id + ":");
		});
		send(get("/api/recurring/" + id), token, null)
				.andExpect(jsonPath("$.lastGeneratedDate").value("2026-06-15"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-15"))
				.andExpect(jsonPath("$.status").value("ACTIVE"));
		send(get("/api/transactions"), token, null).andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].sourceKey").value("recurring:" + id + ":2026-06-15"));
	}

	@Test
	void runningTwiceNeverCreatesDuplicates() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		createInThePast(token, rule(account, "MONTHLY", "2026-05-15", null));

		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(2));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		assertThat(generated()).hasSize(2);

		clock.setDate(LocalDate.of(2026, 7, 20));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(1));
		assertThat(generated()).hasSize(3);
	}

	@Test
	void existingOccurrenceKeyIsSkippedEvenIfTheScheduleWasNotAdvanced() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = createInThePast(token, rule(account, "MONTHLY", "2026-04-15", null));
		Transaction existing = new Transaction();
		existing.setUserId(recurring.get(id).getUserId());
		existing.setId("existing");
		existing.setAccountId(account);
		existing.setDate(LocalDate.of(2026, 4, 15));
		existing.setSourceKey("recurring:" + id + ":2026-04-15");
		transactions.put("existing", existing);

		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(2));
		assertThat(generated()).hasSize(3);
	}

	@Test
	void duplicateKeyFromAConcurrentRunIsTreatedAsAlreadyGenerated() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = createInThePast(token, rule(account, "MONTHLY", "2026-04-15", null));
		when(transactionRepository.save(argThat((Transaction t) -> t != null
				&& ("recurring:" + id + ":2026-05-15").equals(t.getSourceKey())))).thenThrow(new DuplicateKeyException("dup"));

		send(post("/api/recurring/process"), token, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.created").value(2));
		send(get("/api/recurring/" + id), token, null).andExpect(jsonPath("$.nextDueDate").value("2026-07-15"));
	}

	@Test
	void ruleCompletesAfterItsEndDate() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = createInThePast(token, rule(account, "MONTHLY", "2026-05-15", "2026-06-01"));

		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(1));
		send(get("/api/recurring/" + id), token, null)
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.nextDueDate").doesNotExist());
	}

	@Test
	void futureRulesAndPausedRulesGenerateNothingAndResumeSkipsMissedOccurrences() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-07-01", null));
		String id = createInThePast(token, rule(account, "MONTHLY", "2026-03-10", null));

		send(post("/api/recurring/" + id + "/pause"), token, null).andExpect(jsonPath("$.status").value("PAUSED"));
		send(post("/api/recurring/" + id + "/pause"), token, null).andExpect(status().isConflict());
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));

		send(post("/api/recurring/" + id + "/resume"), token, null)
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.nextDueDate").value("2026-07-10"));
		send(post("/api/recurring/" + id + "/resume"), token, null).andExpect(status().isConflict());
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		assertThat(generated()).isEmpty();
	}

	@Test
	void archivedAccountSkipsGenerationAndCannotBeUsedForNewRules() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		createInThePast(token, rule(account, "MONTHLY", "2026-06-01", null));
		send(put("/api/accounts/" + account), token, accountJson("Main").replace("\"isActive\":true", "\"isActive\":false"))
				.andExpect(status().isOk());

		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-06-01", null))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select an active account"));
	}

	@Test
	void validationFailures() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");

		send(post("/api/recurring"), token, "{\"type\":\"EXPENSE\",\"title\":\"\",\"amount\":-1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.title").exists())
				.andExpect(jsonPath("$.data.amount").exists())
				.andExpect(jsonPath("$.data.accountId").exists())
				.andExpect(jsonPath("$.data.frequency").exists())
				.andExpect(jsonPath("$.data.startDate").exists());
		send(post("/api/recurring"), token, rule(account, "MONTHLY", "2026-06-10", "2026-06-01"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("End date must be on or after the start date"));
		send(post("/api/recurring"), token, rule(account, "FORTNIGHTLY", "2026-06-10", null))
				.andExpect(status().isBadRequest());
	}

	@Test
	void usersCannotAccessOrTriggerEachOthersRules() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = newAccount(alice, "Alice account");
		String bobAccount = newAccount(bob, "Bob account");
		String id = createInThePast(alice, rule(aliceAccount, "MONTHLY", "2026-06-01", null));

		send(post("/api/recurring"), bob, rule(aliceAccount, "MONTHLY", "2026-06-01", null))
				.andExpect(status().isNotFound());
		send(get("/api/recurring"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/recurring/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/recurring/" + id), bob, rule(bobAccount, "DAILY", "2026-06-01", null)).andExpect(status().isNotFound());
		send(delete("/api/recurring/" + id), bob, null).andExpect(status().isNotFound());
		send(post("/api/recurring/" + id + "/pause"), bob, null).andExpect(status().isNotFound());

		send(post("/api/recurring/process"), bob, null).andExpect(jsonPath("$.created").value(0));
		assertThat(generated()).isEmpty();
		send(post("/api/recurring/process"), alice, null).andExpect(jsonPath("$.created").value(1));
		send(get("/api/transactions"), bob, null).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void schedulerEntryPointGeneratesForEveryUserWithoutDuplicates() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		createInThePast(alice, rule(newAccount(alice, "A"), "MONTHLY", "2026-06-01", null));
		createInThePast(bob, rule(newAccount(bob, "B"), "MONTHLY", "2026-06-02", null));

		assertThat(recurringService.processAllDue()).isEqualTo(2);
		assertThat(recurringService.processAllDue()).isZero();
		assertThat(generated()).hasSize(2);
		assertThat(generated()).extracting(Transaction::getUserId).doesNotHaveDuplicates();
	}
}
