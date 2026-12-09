package com.financemanager.recurring;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Today" in these tests is 2026-06-15 (see TestClockConfig). */
class RecurringHistoryApiTest extends AbstractApiTest {

	private static String rule(String accountId, String title, String frequency) {
		return "{\"type\":\"EXPENSE\",\"title\":\"" + title + "\",\"amount\":10,\"categoryId\":\"cat-rent\","
				+ "\"accountId\":\"" + accountId + "\",\"frequency\":\"" + frequency + "\",\"startDate\":\"2026-06-01\"}";
	}

	@Test
	void historyListsOnlyTheTransactionsGeneratedByThatRuleNewestFirst() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String weekly = idOf(send(post("/api/recurring"), token, rule(account, "Weekly", "WEEKLY")));
		String monthly = idOf(send(post("/api/recurring"), token, rule(account, "Monthly", "MONTHLY")));
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "cat-food", "2026-06-02"));
		// Creating the rules already generated everything that was due; processing again adds nothing.
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));

		send(get("/api/recurring/" + weekly + "/history"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].date").value("2026-06-15"))
				.andExpect(jsonPath("$[2].date").value("2026-06-01"))
				.andExpect(jsonPath("$[0].title").value("Weekly"))
				.andExpect(jsonPath("$[0].sourceKey").value("recurring:" + weekly + ":2026-06-15"));
		send(get("/api/recurring/" + monthly + "/history"), token, null)
				.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void historyIsEmptyBeforeGenerationAndHiddenFromOtherUsers() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String account = newAccount(alice, "Main");
		String id = idOf(send(post("/api/recurring"), alice,
				rule(account, "Weekly", "WEEKLY").replace("2026-06-01", "2026-07-01")));

		send(get("/api/recurring/" + id + "/history"), alice, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/recurring/" + id + "/history"), bob, null).andExpect(status().isNotFound());
		send(get("/api/recurring/unknown/history"), alice, null).andExpect(status().isNotFound());
	}
}
