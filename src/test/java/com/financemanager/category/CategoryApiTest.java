package com.financemanager.category;

import com.financemanager.AbstractApiTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CategoryApiTest extends AbstractApiTest {

	private String categoryId(String token, String name) throws Exception {
		String body = send(get("/api/categories"), token, null).andReturn().getResponse().getContentAsString();
		List<String> ids = JsonPath.read(body, "$[?(@.name=='" + name + "')].id");
		return ids.get(0);
	}

	private static String category(String name, String type) {
		return "{\"name\":\"" + name + "\",\"type\":\"" + type + "\",\"color\":\"#112233\"}";
	}

	@Test
	void registrationSeedsTheDefaultCategoriesPerUser() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");

		send(get("/api/categories"), alice, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(9))
				.andExpect(jsonPath("$[0].name").value("Salary"))
				.andExpect(jsonPath("$[8].name").value("Others"))
				.andExpect(jsonPath("$[?(@.name=='Salary')].type").value("INCOME"))
				.andExpect(jsonPath("$[?(@.name=='Food')].type").value("EXPENSE"))
				.andExpect(jsonPath("$[0].userId").doesNotExist());
		assertThat(categories).hasSize(18);

		// Bob cannot read, change or delete Alice's category.
		String aliceFood = categoryId(alice, "Food");
		send(get("/api/categories/" + aliceFood), bob, null).andExpect(status().isNotFound());
		send(put("/api/categories/" + aliceFood), bob, category("Hack", "EXPENSE")).andExpect(status().isNotFound());
		send(delete("/api/categories/" + aliceFood), bob, null).andExpect(status().isNotFound());
	}

	@Test
	void usersWithoutCategoriesGetTheDefaultsOnFirstRead() throws Exception {
		String token = registerAndGetToken("a@example.com");
		categories.clear();
		send(get("/api/categories"), token, null).andExpect(jsonPath("$.length()").value(9));
	}

	@Test
	void crudLifecycleAndValidation() throws Exception {
		String token = registerAndGetToken("a@example.com");

		String id = idOf(send(post("/api/categories"), token, category("Gifts", "EXPENSE"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Gifts"))
				.andExpect(jsonPath("$.color").value("#112233")));
		send(get("/api/categories/" + id), token, null).andExpect(jsonPath("$.type").value("EXPENSE"));
		send(put("/api/categories/" + id), token, category("Presents", "EXPENSE"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Presents"));

		send(post("/api/categories"), token, category("presents", "EXPENSE")).andExpect(status().isConflict());
		send(post("/api/categories"), token, category("Presents", "INCOME")).andExpect(status().isCreated());

		send(post("/api/categories"), token, "{\"name\":\"\",\"type\":\"EXPENSE\",\"color\":\"red\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.color").exists());
		send(post("/api/categories"), token, "{\"name\":\"X\",\"type\":\"OTHER\"}").andExpect(status().isBadRequest());

		send(delete("/api/categories/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/categories/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void categoriesInUseCannotBeDeletedOrRetyped() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String food = categoryId(token, "Food");
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", food, "2026-06-01"))
				.andExpect(status().isCreated());

		send(delete("/api/categories/" + food), token, null).andExpect(status().isConflict());
		send(put("/api/categories/" + food), token, category("Food", "INCOME")).andExpect(status().isConflict());
		send(put("/api/categories/" + food), token, category("Groceries", "EXPENSE")).andExpect(status().isOk());

		String unused = categoryId(token, "Rent");
		send(delete("/api/categories/" + unused), token, null).andExpect(status().isNoContent());
	}

	@Test
	void categoryTypeMustMatchTransactionsAndRecurringAndBeExpenseForBudgetsAndBills() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String food = categoryId(token, "Food");
		String salary = categoryId(token, "Salary");

		send(post("/api/transactions"), token, transactionJson(account, "INCOME", food, "2026-06-01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Category must match the transaction type"));
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", salary, "2026-06-01"))
				.andExpect(status().isBadRequest());
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "missing", "2026-06-01"))
				.andExpect(status().isNotFound());
		String txId = idOf(send(post("/api/transactions"), token, transactionJson(account, "INCOME", salary, "2026-06-01"))
				.andExpect(status().isCreated()));
		send(put("/api/transactions/" + txId), token, transactionJson(account, "INCOME", food, "2026-06-01"))
				.andExpect(status().isBadRequest());

		send(post("/api/budgets"), token, "{\"name\":\"B\",\"categoryId\":\"" + salary
				+ "\",\"amount\":100,\"period\":\"YEARLY\",\"year\":2026}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select an expense category"));
		send(post("/api/budgets"), token, "{\"name\":\"B\",\"categoryId\":\"" + food
				+ "\",\"amount\":100,\"period\":\"YEARLY\",\"year\":2026}").andExpect(status().isCreated());

		String bill = "{\"name\":\"Power\",\"amount\":10,\"categoryId\":\"%s\",\"accountId\":\"" + account
				+ "\",\"dueDate\":\"2026-07-01\",\"frequency\":\"MONTHLY\"}";
		send(post("/api/bills"), token, bill.formatted(salary)).andExpect(status().isBadRequest());
		send(post("/api/bills"), token, bill.formatted(food)).andExpect(status().isCreated());

		String rule = "{\"type\":\"%s\",\"title\":\"R\",\"amount\":10,\"categoryId\":\"%s\",\"accountId\":\"" + account
				+ "\",\"frequency\":\"MONTHLY\",\"startDate\":\"2026-07-01\"}";
		send(post("/api/recurring"), token, rule.formatted("EXPENSE", salary)).andExpect(status().isBadRequest());
		send(post("/api/recurring"), token, rule.formatted("INCOME", salary)).andExpect(status().isCreated());
	}

	@Test
	void anotherUsersCategoryCannotBeUsed() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceFood = categoryId(alice, "Food");
		String bobAccount = newAccount(bob, "Main");

		send(post("/api/transactions"), bob, transactionJson(bobAccount, "EXPENSE", aliceFood, "2026-06-01"))
				.andExpect(status().isNotFound());
	}
}
