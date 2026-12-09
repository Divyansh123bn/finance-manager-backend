package com.financemanager;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One user's records are invisible and untouchable to another user, on every id route and through every reference. */
class CrossUserIsolationApiTest extends AbstractApiTest {

	private static final String PAYLOADS = read();

	private static String read() {
		try {
			return new ClassPathResource("frontend-payloads.json").getContentAsString(StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private String alice;
	private String bob;
	private String foodA;
	private String salaryA;
	private String accountA = "";
	private String account2A = "";

	private String payload(String key) {
		return JsonPath.parse((Object) JsonPath.read(PAYLOADS, "$." + key)).jsonString()
				.replace("@expense", foodA).replace("@income", salaryA).replace("@account2", account2A).replace("@account", accountA);
	}

	private String categoryId(String token, String name) throws Exception {
		String body = send(get("/api/categories"), token, null).andReturn().getResponse().getContentAsString();
		List<String> ids = JsonPath.read(body, "$[?(@.name=='" + name + "')].id");
		return ids.get(0);
	}

	private String create(String path, String key) throws Exception {
		return idOf(send(post(path), alice, payload(key)).andExpect(status().isCreated()));
	}

	@Test
	void otherUsersCannotReadChangeDeleteOrReferenceAnything() throws Exception {
		alice = registerAndGetToken("alice@example.com");
		bob = registerAndGetToken("bob@example.com");
		foodA = categoryId(alice, "Food");
		salaryA = categoryId(alice, "Salary");
		accountA = create("/api/accounts", "account");
		account2A = create("/api/accounts", "account2");
		String transaction = create("/api/transactions", "transactionExpense");
		String transfer = create("/api/transfers", "transfer");
		String budget = create("/api/budgets", "budgetMonthly");
		String recurringRule = create("/api/recurring", "recurringExpense");
		String bill = create("/api/bills", "bill");
		String goal = create("/api/goals", "goalCreate");
		String entry = idOf(send(post("/api/goals/" + goal + "/contributions"), alice, payload("contribution")).andExpect(status().isCreated()));
		String category = create("/api/categories", "category");

		// id routes: always 404 for Bob, with Alice's own valid payloads so only ownership can be the reason.
		String[][] resources = {
				{"/api/accounts/" + accountA, "account"}, {"/api/transactions/" + transaction, "transactionExpense"},
				{"/api/transfers/" + transfer, "transfer"}, {"/api/budgets/" + budget, "budgetMonthly"},
				{"/api/recurring/" + recurringRule, "recurringExpense"}, {"/api/bills/" + bill, "bill"},
				{"/api/goals/" + goal, "goalUpdate"}, {"/api/categories/" + category, "category"},
				{"/api/goals/" + goal + "/contributions/" + entry, "contribution"},
		};
		for (String[] r : resources) {
			if (!r[0].contains("/contributions/")) {
				send(get(r[0]), bob, null).andExpect(status().isNotFound());
			}
			send(put(r[0]), bob, payload(r[1])).andExpect(status().isNotFound());
			send(delete(r[0]), bob, null).andExpect(status().isNotFound());
		}
		for (String action : new String[] {"/api/recurring/" + recurringRule + "/pause", "/api/recurring/" + recurringRule + "/resume",
				"/api/bills/" + bill + "/pay"}) {
			send(post(action), bob, null).andExpect(status().isNotFound());
		}
		send(get("/api/recurring/" + recurringRule + "/history"), bob, null).andExpect(status().isNotFound());
		send(get("/api/bills/" + bill + "/payments"), bob, null).andExpect(status().isNotFound());
		send(put("/api/goals/" + goal + "/status"), bob, "{\"status\":\"PAUSED\"}").andExpect(status().isNotFound());
		send(get("/api/goals/" + goal + "/contributions"), bob, null).andExpect(status().isNotFound());
		send(post("/api/goals/" + goal + "/contributions"), bob, payload("contribution").replace("req-1", "req-b"))
				.andExpect(status().isNotFound());

		// Lists are empty for Bob and his export holds nothing of Alice's.
		for (String list : new String[] {"/api/accounts", "/api/transactions", "/api/transfers", "/api/budgets", "/api/recurring",
				"/api/bills", "/api/goals", "/api/goals/contributions"}) {
			send(get(list), bob, null).andExpect(jsonPath("$.length()").value(0));
		}
		String bobExport = send(get("/api/data/export"), bob, null).andReturn().getResponse().getContentAsString();
		for (String aliceId : List.of(accountA, transaction, transfer, budget, recurringRule, bill, goal, entry, foodA)) {
			assertThat(bobExport).doesNotContain(aliceId);
		}

		// Bob cannot point his own records at Alice's accounts or categories.
		String bobAccount = idOf(send(post("/api/accounts"), bob, payload("account2")).andExpect(status().isCreated()));
		for (String[] r : new String[][] {{"/api/transactions", "transactionExpense"}, {"/api/transfers", "transfer"},
				{"/api/budgets", "budgetMonthly"}, {"/api/recurring", "recurringExpense"}, {"/api/bills", "bill"},
				{"/api/goals", "goalUpdate"}}) {
			send(post(r[0]), bob, payload(r[1])).andExpect(status().isNotFound());
		}
		assertThat(bobAccount).isNotEqualTo(account2A);

		// Alice's data is unchanged after all of that.
		send(get("/api/accounts"), alice, null).andExpect(jsonPath("$.length()").value(2));
		send(get("/api/goals/" + goal), alice, null).andExpect(jsonPath("$.name").value("Laptop"));
		send(get("/api/goals/contributions"), alice, null).andExpect(jsonPath("$.length()").value(2));
	}
}
