package com.financemanager.budget;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BudgetApiTest extends AbstractApiTest {

	private static String monthly(String category, int month, int year, String amount) {
		return "{\"name\":\"Food\",\"categoryId\":\"" + category + "\",\"amount\":" + amount
				+ ",\"period\":\"MONTHLY\",\"month\":" + month + ",\"year\":" + year + ",\"alertThreshold\":75}";
	}

	private void spend(String token, String accountId, String type, String category, String date) throws Exception {
		send(post("/api/transactions"), token, transactionJson(accountId, type, category, date))
				.andExpect(status().isCreated());
	}

	@Test
	void crudLifecycle() throws Exception {
		String token = registerAndGetToken("a@example.com");

		String id = idOf(send(post("/api/budgets"), token, monthly("cat-food", 3, 2026, "1000"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.period").value("MONTHLY"))
				.andExpect(jsonPath("$.startDate").value("2026-03-01"))
				.andExpect(jsonPath("$.endDate").value("2026-03-31"))
				.andExpect(jsonPath("$.alertThreshold").value(75))
				.andExpect(jsonPath("$.userId").doesNotExist()));

		send(get("/api/budgets"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/budgets/" + id), token, null).andExpect(jsonPath("$.id").value(id));
		send(put("/api/budgets/" + id), token, monthly("cat-food", 4, 2026, "1500"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.startDate").value("2026-04-01"))
				.andExpect(jsonPath("$.amount").value(1500));
		send(delete("/api/budgets/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/budgets/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void calculatesSpentRemainingUtilizationAndStatus() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = idOf(send(post("/api/budgets"), token, monthly("cat-food", 3, 2026, "1000")));

		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.spent").value(0.0))
				.andExpect(jsonPath("$.remaining").value(1000.0))
				.andExpect(jsonPath("$.status").value("NORMAL"));

		for (String date : new String[] {"2026-03-01", "2026-03-15", "2026-03-31"}) {
			spend(token, account, "EXPENSE", "cat-food", date);
		}
		// Not counted: other month, income, other category.
		spend(token, account, "EXPENSE", "cat-food", "2026-04-01");
		spend(token, account, "INCOME", "cat-salary", "2026-03-10");
		spend(token, account, "EXPENSE", "cat-rent", "2026-03-10");

		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.spent").value(752.25))
				.andExpect(jsonPath("$.remaining").value(247.75))
				.andExpect(jsonPath("$.overspent").value(0.0))
				.andExpect(jsonPath("$.utilizationPercent").value(75.23))
				.andExpect(jsonPath("$.status").value("WARNING"));

		spend(token, account, "EXPENSE", "cat-food", "2026-03-20");
		spend(token, account, "EXPENSE", "cat-food", "2026-03-21");

		send(get("/api/budgets"), token, null)
				.andExpect(jsonPath("$[0].spent").value(1253.75))
				.andExpect(jsonPath("$[0].remaining").value(-253.75))
				.andExpect(jsonPath("$[0].overspent").value(253.75))
				.andExpect(jsonPath("$[0].utilizationPercent").value(125.38))
				.andExpect(jsonPath("$[0].status").value("EXCEEDED"));
	}

	@Test
	void yearlyPeriodUsesTheWholeYear() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		spend(token, account, "EXPENSE", "cat-food", "2026-01-05");
		spend(token, account, "EXPENSE", "cat-food", "2026-12-31");
		spend(token, account, "EXPENSE", "cat-food", "2027-01-01");

		send(post("/api/budgets"), token,
				"{\"name\":\"Year\",\"categoryId\":\"cat-food\",\"amount\":1000,\"period\":\"YEARLY\",\"year\":2026}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.startDate").value("2026-01-01"))
				.andExpect(jsonPath("$.endDate").value("2026-12-31"))
				.andExpect(jsonPath("$.month").doesNotExist())
				.andExpect(jsonPath("$.spent").value(501.5));
	}

	@Test
	void rejectsDuplicateBudgets() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = idOf(send(post("/api/budgets"), token, monthly("cat-food", 3, 2026, "1000")));

		send(post("/api/budgets"), token, monthly("cat-food", 3, 2026, "50")).andExpect(status().isConflict());
		send(post("/api/budgets"), token, monthly("cat-rent", 3, 2026, "50")).andExpect(status().isCreated());
		String april = idOf(send(post("/api/budgets"), token, monthly("cat-food", 4, 2026, "50")));
		send(put("/api/budgets/" + april), token, monthly("cat-food", 3, 2026, "50")).andExpect(status().isConflict());
		send(put("/api/budgets/" + id), token, monthly("cat-food", 3, 2026, "2000")).andExpect(status().isOk());

	}

	@Test
	void validationFailures() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/budgets"), token,
				"{\"name\":\"\",\"categoryId\":\"\",\"amount\":0,\"alertThreshold\":101}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.categoryId").exists())
				.andExpect(jsonPath("$.data.amount").exists())
				.andExpect(jsonPath("$.data.period").exists())
				.andExpect(jsonPath("$.data.alertThreshold").exists());

		send(post("/api/budgets"), token,
				"{\"name\":\"x\",\"categoryId\":\"c\",\"amount\":10,\"period\":\"MONTHLY\",\"year\":2026}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select a month"));
		// Only MONTHLY and YEARLY exist, as in the frontend.
		send(post("/api/budgets"), token, "{\"name\":\"Trip\",\"categoryId\":\"cat-food\",\"amount\":500,\"period\":\"CUSTOM\","
				+ "\"year\":2026,\"startDate\":\"2026-06-01\",\"endDate\":\"2026-06-30\"}").andExpect(status().isBadRequest());
		send(post("/api/budgets"), token,
				"{\"name\":\"x\",\"categoryId\":\"c\",\"amount\":10,\"period\":\"MONTHLY\",\"month\":13,\"year\":2026}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.month").exists());
	}

	@Test
	void usersCannotSeeOrChangeEachOthersBudgetsAndSpendingIsPerUser() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = newAccount(alice, "Alice account");
		spend(alice, aliceAccount, "EXPENSE", "cat-food", "2026-03-10");
		String id = idOf(send(post("/api/budgets"), alice, monthly("cat-food", 3, 2026, "1000")));

		send(get("/api/budgets"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/budgets/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/budgets/" + id), bob, monthly("cat-food", 3, 2026, "1")).andExpect(status().isNotFound());
		send(delete("/api/budgets/" + id), bob, null).andExpect(status().isNotFound());

		// Bob can use the same category/period and sees none of Alice's spending.
		send(post("/api/budgets"), bob, monthly("cat-food", 3, 2026, "1000")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.spent").value(0.0));
		send(get("/api/budgets/" + id), alice, null).andExpect(jsonPath("$.spent").value(250.75));
	}
}
