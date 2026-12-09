package com.financemanager.category;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * One category rule for every module, on create and on update: the category must be the user's own (404 otherwise),
 * transactions and recurring rules need a category of their own type, budgets and bills need an expense category.
 * The message names what to fix: "Category must match the transaction type" when an income item is given an expense
 * category, "Select an expense category" whenever an expense is required.
 */
class CategoryConsistencyApiTest extends AbstractApiTest {

	private static final String MUST_MATCH = "Category must match the transaction type";
	private static final String EXPENSE_ONLY = "Select an expense category";

	private String account;
	private String token;

	private void setUp() throws Exception {
		token = registerAndGetToken("a@example.com");
		account = newAccount(token, "Main", "1000");
	}

	private String budget(String category) {
		return "{\"name\":\"B\",\"categoryId\":\"" + category + "\",\"amount\":100,\"period\":\"YEARLY\",\"year\":2026}";
	}

	private String bill(String category) {
		return "{\"name\":\"Power\",\"amount\":10,\"categoryId\":\"" + category + "\",\"accountId\":\"" + account
				+ "\",\"dueDate\":\"2026-07-01\",\"frequency\":\"MONTHLY\"}";
	}

	private String rule(String type, String category) {
		return "{\"type\":\"" + type + "\",\"title\":\"R\",\"amount\":10,\"categoryId\":\"" + category
				+ "\",\"accountId\":\"" + account + "\",\"frequency\":\"MONTHLY\",\"startDate\":\"2026-07-01\"}";
	}

	@Test
	void transactionsRequireTheirOwnType() throws Exception {
		setUp();
		String id = idOf(send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "cat-food", "2026-06-01"))
				.andExpect(status().isCreated()));

		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "cat-salary", "2026-06-01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(post("/api/transactions"), token, transactionJson(account, "INCOME", "cat-food", "2026-06-01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(MUST_MATCH));
		send(put("/api/transactions/" + id), token, transactionJson(account, "EXPENSE", "cat-salary", "2026-06-01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(put("/api/transactions/" + id), token, transactionJson(account, "INCOME", "cat-food", "2026-06-01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(MUST_MATCH));
		send(put("/api/transactions/" + id), token, transactionJson(account, "INCOME", "cat-salary", "2026-06-01"))
				.andExpect(status().isOk());
	}

	@Test
	void budgetsRequireAnExpenseCategoryOnCreateAndUpdate() throws Exception {
		setUp();
		String id = idOf(send(post("/api/budgets"), token, budget("cat-food")).andExpect(status().isCreated()));

		send(post("/api/budgets"), token, budget("cat-salary"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(put("/api/budgets/" + id), token, budget("cat-salary"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(put("/api/budgets/" + id), token, budget("cat-rent")).andExpect(status().isOk());
	}

	@Test
	void billsRequireAnExpenseCategoryOnCreateAndUpdate() throws Exception {
		setUp();
		String id = idOf(send(post("/api/bills"), token, bill("cat-utilities")).andExpect(status().isCreated()));

		send(post("/api/bills"), token, bill("cat-freelance"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(put("/api/bills/" + id), token, bill("cat-freelance"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(put("/api/bills/" + id), token, bill("cat-rent")).andExpect(status().isOk());
	}

	@Test
	void recurringRulesRequireTheirOwnTypeOnCreateAndUpdate() throws Exception {
		setUp();
		String id = idOf(send(post("/api/recurring"), token, rule("EXPENSE", "cat-rent")).andExpect(status().isCreated()));

		send(post("/api/recurring"), token, rule("EXPENSE", "cat-salary"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(EXPENSE_ONLY));
		send(post("/api/recurring"), token, rule("INCOME", "cat-rent"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(MUST_MATCH));
		send(put("/api/recurring/" + id), token, rule("INCOME", "cat-rent"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(MUST_MATCH));
		send(put("/api/recurring/" + id), token, rule("INCOME", "cat-freelance")).andExpect(status().isOk());
	}

	@Test
	void unknownAndForeignCategoriesAreNotFoundEverywhere() throws Exception {
		setUp();
		String other = registerAndGetToken("b@example.com");
		String foreign = idOf(send(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/categories"), other,
				"{\"name\":\"Mine\",\"type\":\"EXPENSE\"}").andExpect(status().isCreated()));

		for (String category : new String[] {"missing", foreign}) {
			send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", category, "2026-06-01"))
					.andExpect(status().isNotFound());
			send(post("/api/budgets"), token, budget(category)).andExpect(status().isNotFound());
			send(post("/api/bills"), token, bill(category)).andExpect(status().isNotFound());
			send(post("/api/recurring"), token, rule("EXPENSE", category)).andExpect(status().isNotFound());
		}
	}
}
