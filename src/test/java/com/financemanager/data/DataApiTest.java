package com.financemanager.data;

import com.financemanager.AbstractApiTest;
import com.financemanager.transaction.Transaction;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Today" in these tests is 2026-06-15 (see TestClockConfig). */
class DataApiTest extends AbstractApiTest {

	private String body(String token, String path) throws Exception {
		return send(get(path), token, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private String categoryId(String token, String name) throws Exception {
		List<String> ids = JsonPath.read(body(token, "/api/categories"), "$[?(@.name=='" + name + "')].id");
		return ids.get(0);
	}

	private List<String> ids(String token, String path) throws Exception {
		return JsonPath.read(body(token, path), "$[*].id");
	}

	private Map<String, Double> balancesByName(String token) throws Exception {
		List<Map<String, Object>> accountList = JsonPath.read(body(token, "/api/accounts"), "$");
		return accountList.stream().collect(java.util.stream.Collectors.toMap(a -> (String) a.get("name"),
				a -> ((Number) a.get("balance")).doubleValue()));
	}

	/** A user with every kind of record, including generated recurring transactions and a paid bill. */
	private String seed(String email) throws Exception {
		String token = registerAndGetToken(email);
		String main = newAccount(token, "Main", "5000");
		String savings = newAccount(token, "Savings", "1000");
		String food = categoryId(token, "Food");
		String salary = categoryId(token, "Salary");

		send(post("/api/transactions"), token, transactionJson(main, "INCOME", salary, "2026-06-01", "1000"))
				.andExpect(status().isCreated());
		send(post("/api/transactions"), token, transactionJson(main, "EXPENSE", food, "2026-06-02", "200"))
				.andExpect(status().isCreated());
		send(post("/api/transfers"), token, "{\"fromAccountId\":\"" + main + "\",\"toAccountId\":\"" + savings
				+ "\",\"amount\":300,\"date\":\"2026-06-03\",\"description\":\"Save\"}").andExpect(status().isCreated());
		send(post("/api/budgets"), token, "{\"name\":\"Food\",\"categoryId\":\"" + food
				+ "\",\"amount\":1000,\"period\":\"MONTHLY\",\"month\":6,\"year\":2026,\"alertThreshold\":80}")
				.andExpect(status().isCreated());
		send(post("/api/recurring"), token, "{\"type\":\"EXPENSE\",\"title\":\"Gym\",\"amount\":10,\"categoryId\":\""
				+ food + "\",\"accountId\":\"" + main + "\",\"frequency\":\"WEEKLY\",\"startDate\":\"2026-06-01\"}")
				.andExpect(status().isCreated());
		String bill = idOf(send(post("/api/bills"), token, "{\"name\":\"Power\",\"amount\":40,\"categoryId\":\"" + food
				+ "\",\"accountId\":\"" + main + "\",\"dueDate\":\"2026-06-20\",\"frequency\":\"MONTHLY\"}")
				.andExpect(status().isCreated()));
		send(post("/api/bills/" + bill + "/pay"), token, null).andExpect(status().isOk());
		String goal = idOf(send(post("/api/goals"), token, "{\"name\":\"Trip\",\"targetAmount\":1000,"
				+ "\"currentAmount\":100,\"targetDate\":\"2026-12-31\",\"category\":\"VACATION\",\"priority\":\"HIGH\","
				+ "\"accountId\":\"" + main + "\"}").andExpect(status().isCreated()));
		send(post("/api/goals/" + goal + "/contributions"), token, "{\"type\":\"CONTRIBUTION\",\"amount\":50,"
				+ "\"date\":\"2026-06-10\",\"accountId\":\"" + main + "\",\"notes\":\"top-up\",\"requestId\":\"r-1\"}")
				.andExpect(status().isCreated());
		return token;
	}

	@Test
	void exportContainsEverythingTheUserOwnsAndNothingElse() throws Exception {
		String alice = seed("alice@example.com");
		String bob = seed("bob@example.com");

		String export = body(alice, "/api/data/export");
		assertThat((String) JsonPath.read(export, "$.format")).isEqualTo("finance-manager-backup");
		assertThat((Integer) JsonPath.read(export, "$.version")).isEqualTo(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.categories")).hasSize(9);
		assertThat((List<?>) JsonPath.read(export, "$.data.accounts")).hasSize(2);
		assertThat((List<?>) JsonPath.read(export, "$.data.transactions")).hasSize(2 + 3 + 1);
		assertThat((List<?>) JsonPath.read(export, "$.data.transfers")).hasSize(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.budgets")).hasSize(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.recurring")).hasSize(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.bills")).hasSize(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.goals")).hasSize(1);
		assertThat((List<?>) JsonPath.read(export, "$.data.contributions")).hasSize(2);
		assertThat((String) JsonPath.read(export, "$.settings.profile.email")).isEqualTo("alice@example.com");

		Set<String> aliceIds = new HashSet<>(ids(alice, "/api/accounts"));
		aliceIds.retainAll(new HashSet<>(ids(bob, "/api/accounts")));
		assertThat(aliceIds).isEmpty();
		mockMvc.perform(get("/api/data/export")).andExpect(status().isUnauthorized());
	}

	@Test
	void importRebuildsTheDataForAnotherUserWithRemappedIdsAndSameBalances() throws Exception {
		String alice = seed("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String export = body(alice, "/api/data/export");
		Map<String, Double> aliceBalances = balancesByName(alice);

		send(post("/api/data/import"), bob, export)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accounts").value(2))
				.andExpect(jsonPath("$.transactions").value(6))
				.andExpect(jsonPath("$.contributions").value(2));

		assertThat(balancesByName(bob)).isEqualTo(aliceBalances);
		Set<String> shared = new HashSet<>(ids(bob, "/api/accounts"));
		shared.retainAll(new HashSet<>(ids(alice, "/api/accounts")));
		assertThat(shared).isEmpty();

		// References point at Bob's own records.
		Set<String> bobAccounts = new HashSet<>(ids(bob, "/api/accounts"));
		Set<String> bobCategories = new HashSet<>(ids(bob, "/api/categories"));
		for (String id : ids(bob, "/api/transactions")) {
			Transaction t = transactions.get(id);
			assertThat(bobAccounts).contains(t.getAccountId());
			assertThat(bobCategories).contains(t.getCategoryId());
		}
		String bobRecurring = ids(bob, "/api/recurring").get(0);
		String bobBill = ids(bob, "/api/bills").get(0);
		String bobGoal = ids(bob, "/api/goals").get(0);
		send(get("/api/recurring/" + bobRecurring + "/history"), bob, null).andExpect(jsonPath("$.length()").value(3));
		send(get("/api/bills/" + bobBill + "/payments"), bob, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/goals/" + bobGoal), bob, null).andExpect(jsonPath("$.currentAmount").value(150.0));
		List<String> requestIds = JsonPath.read(body(bob, "/api/goals/contributions"), "$[*].requestId");
		assertThat(requestIds).contains("initial:" + bobGoal, "r-1");

		// Re-importing replaces rather than duplicates, and Alice is never touched.
		send(post("/api/data/import"), bob, export).andExpect(status().isOk());
		assertThat(ids(bob, "/api/transactions")).hasSize(6);
		assertThat(ids(bob, "/api/accounts")).hasSize(2);
		assertThat(ids(bob, "/api/categories")).hasSize(9);
		assertThat(balancesByName(alice)).isEqualTo(aliceBalances);
		assertThat(ids(alice, "/api/transactions")).hasSize(6);
	}

	@Test
	void importAppliesTheBackupSettings() throws Exception {
		String alice = seed("alice@example.com");
		send(put("/api/settings"), alice, "{\"profile\":{\"fullName\":\"Asha\",\"email\":\"\",\"phone\":\"\",\"avatarUrl\":\"\"},"
				+ "\"appearance\":{\"theme\":\"dark\"},\"regional\":{\"currency\":\"USD\",\"dateFormat\":\"YYYY-MM-DD\","
				+ "\"weekStartsOn\":0},\"notifications\":{\"billReminders\":true,\"overdueBills\":true,"
				+ "\"budgetWarnings\":true,\"goalReminders\":true,\"recurringReminders\":true},"
				+ "\"preferences\":{\"dashboardRange\":\"CURRENT_MONTH\",\"transactionSort\":\"newest\","
				+ "\"landingPage\":\"/\",\"density\":\"comfortable\"}}").andExpect(status().isOk());
		String export = body(alice, "/api/data/export");
		String bob = registerAndGetToken("bob@example.com");

		send(post("/api/data/import"), bob, export).andExpect(status().isOk());
		send(get("/api/settings"), bob, null)
				.andExpect(jsonPath("$.appearance.theme").value("dark"))
				.andExpect(jsonPath("$.regional.currency").value("USD"));
	}

	@Test
	void invalidBackupsAreRejectedWithoutChangingAnything() throws Exception {
		String alice = seed("alice@example.com");
		String bob = seed("bob@example.com");
		String export = body(alice, "/api/data/export");
		Map<String, Double> before = balancesByName(bob);

		send(post("/api/data/import"), bob, export.replace("finance-manager-backup", "something-else"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("This is not a Finance Manager backup file."));
		send(post("/api/data/import"), bob, export.replaceFirst("\"version\":1", "\"version\":2"))
				.andExpect(status().isBadRequest());
		send(post("/api/data/import"), bob, "{\"format\":\"finance-manager-backup\",\"version\":1}")
				.andExpect(status().isBadRequest());
		send(post("/api/data/import"), bob, "not json").andExpect(status().isBadRequest());

		String firstAccountId = JsonPath.read(export, "$.data.accounts[0].id");
		String broken = export.replace("\"accountId\":\"" + firstAccountId + "\"", "\"accountId\":\"ghost\"");
		send(post("/api/data/import"), bob, broken)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("refers to a missing account")));

		String badCategoryType = export.replace("\"name\":\"Food\",\"type\":\"EXPENSE\"", "\"name\":\"Food\",\"type\":\"INCOME\"");
		send(post("/api/data/import"), bob, badCategoryType).andExpect(status().isBadRequest());

		assertThat(balancesByName(bob)).isEqualTo(before);
		assertThat(ids(bob, "/api/transactions")).hasSize(6);
		assertThat(ids(bob, "/api/categories")).hasSize(9);
	}

	@Test
	void aFailureWhileWritingRestoresThePreviousData() throws Exception {
		String alice = seed("alice@example.com");
		String bob = seed("bob@example.com");
		String export = body(alice, "/api/data/export");
		List<String> bobTransactionsBefore = ids(bob, "/api/transactions");
		Map<String, Double> before = balancesByName(bob);

		doThrow(new IllegalStateException("db down")).doAnswer(saveAll(transactions, Transaction::getId, Transaction::setId))
				.when(transactionRepository).saveAll(anyIterable());
		send(post("/api/data/import"), bob, export).andExpect(status().isInternalServerError());

		assertThat(ids(bob, "/api/transactions")).containsExactlyInAnyOrderElementsOf(bobTransactionsBefore);
		assertThat(balancesByName(bob)).isEqualTo(before);
		assertThat(ids(bob, "/api/categories")).hasSize(9);
	}

	@Test
	void clearRemovesOnlyTheCallersDataAndRestoresDefaultCategories() throws Exception {
		String alice = seed("alice@example.com");
		String bob = seed("bob@example.com");
		send(put("/api/settings"), alice, "{\"profile\":{\"fullName\":\"Asha\",\"email\":\"\",\"phone\":\"\",\"avatarUrl\":\"\"},"
				+ "\"appearance\":{\"theme\":\"dark\"},\"regional\":{\"currency\":\"INR\",\"dateFormat\":\"DD/MM/YYYY\","
				+ "\"weekStartsOn\":1},\"notifications\":{\"billReminders\":true,\"overdueBills\":true,"
				+ "\"budgetWarnings\":true,\"goalReminders\":true,\"recurringReminders\":true},"
				+ "\"preferences\":{\"dashboardRange\":\"CURRENT_MONTH\",\"transactionSort\":\"newest\","
				+ "\"landingPage\":\"/\",\"density\":\"comfortable\"}}").andExpect(status().isOk());
		send(post("/api/categories"), alice, "{\"name\":\"Custom\",\"type\":\"EXPENSE\"}").andExpect(status().isCreated());

		send(delete("/api/data"), alice, null).andExpect(status().isNoContent());

		for (String path : List.of("/api/accounts", "/api/transactions", "/api/transfers", "/api/budgets",
				"/api/recurring", "/api/bills", "/api/goals", "/api/goals/contributions")) {
			assertThat(ids(alice, path)).as(path).isEmpty();
		}
		send(get("/api/categories"), alice, null)
				.andExpect(jsonPath("$.length()").value(9))
				.andExpect(jsonPath("$[?(@.name=='Custom')]").isEmpty());
		send(get("/api/settings"), alice, null).andExpect(jsonPath("$.appearance.theme").value("dark"));

		assertThat(ids(bob, "/api/accounts")).hasSize(2);
		assertThat(ids(bob, "/api/transactions")).hasSize(6);
		assertThat(ids(bob, "/api/goals")).hasSize(1);
		mockMvc.perform(delete("/api/data")).andExpect(status().isUnauthorized());
	}
}
