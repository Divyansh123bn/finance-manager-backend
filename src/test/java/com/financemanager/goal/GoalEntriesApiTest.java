package com.financemanager.goal;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Listing all entries and editing one. "Today" is 2026-06-15 (see TestClockConfig). */
class GoalEntriesApiTest extends AbstractApiTest {

	private static int requestCounter;

	private static String entry(String type, String amount, String date, String accountId, String notes) {
		return "{\"type\":\"" + type + "\",\"amount\":" + amount + ",\"date\":\"" + date + "\",\"notes\":\"" + notes
				+ "\"" + (accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"") + ",\"requestId\":\"rid-" + (++requestCounter) + "\"}";
	}

	private String newGoal(String token, String target) throws Exception {
		return idOf(send(post("/api/goals"), token, "{\"name\":\"G\",\"targetAmount\":" + target
				+ ",\"targetDate\":\"2026-12-31\",\"category\":\"GENERAL\",\"priority\":\"LOW\"}")
				.andExpect(status().isCreated()));
	}

	private String addEntry(String token, String goal, String json) throws Exception {
		return idOf(send(post("/api/goals/" + goal + "/contributions"), token, json).andExpect(status().isCreated()));
	}

	@Test
	void listsEntriesOfAllGoalsForTheCallerOnly() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String g1 = newGoal(alice, "1000");
		String g2 = newGoal(alice, "2000");
		addEntry(alice, g1, entry("CONTRIBUTION", "10", "2026-06-01", null, "a"));
		addEntry(alice, g2, entry("CONTRIBUTION", "20", "2026-06-05", null, "b"));
		addEntry(bob, newGoal(bob, "500"), entry("CONTRIBUTION", "99", "2026-06-02", null, "c"));

		send(get("/api/goals/contributions"), alice, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].goalId").value(g2))
				.andExpect(jsonPath("$[1].goalId").value(g1))
				.andExpect(jsonPath("$[0].userId").doesNotExist());
		send(get("/api/goals/contributions"), bob, null).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void editsAnEntryAndKeepsItsRequestId() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String goal = newGoal(token, "1000");
		String id = idOf(send(post("/api/goals/" + goal + "/contributions"), token,
				entry("CONTRIBUTION", "100", "2026-06-01", null, "first").replaceAll("rid-\\d+", "req-1"))
				.andExpect(status().isCreated()));

		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "250.50", "2026-06-03", null, " fixed "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.amount").value(250.5))
				.andExpect(jsonPath("$.date").value("2026-06-03"))
				.andExpect(jsonPath("$.notes").value("fixed"))
				.andExpect(jsonPath("$.requestId").value("req-1"));
		send(get("/api/goals/" + goal), token, null)
				.andExpect(jsonPath("$.currentAmount").value(250.5))
				.andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void editReachingTheTargetCompletesTheGoal() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String goal = newGoal(token, "500");
		String id = addEntry(token, goal, entry("CONTRIBUTION", "100", "2026-06-01", null, "x"));

		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "500", "2026-06-01", null, "x")).andExpect(status().isOk());
		send(get("/api/goals/" + goal), token, null)
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.completedDate").value("2026-06-15"));
	}

	@Test
	void editCannotMakeTheSavedAmountNegative() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String goal = newGoal(token, "1000");
		String contribution = addEntry(token, goal, entry("CONTRIBUTION", "100", "2026-06-01", null, "in"));
		addEntry(token, goal, entry("WITHDRAWAL", "80", "2026-06-02", null, "out"));

		send(put("/api/goals/" + goal + "/contributions/" + contribution), token,
				entry("CONTRIBUTION", "50", "2026-06-01", null, "in")).andExpect(status().isBadRequest());
		send(put("/api/goals/" + goal + "/contributions/" + contribution), token,
				entry("CONTRIBUTION", "100", "2026-06-05", null, "in")).andExpect(status().isBadRequest());
		send(put("/api/goals/" + goal + "/contributions/" + contribution), token,
				entry("CONTRIBUTION", "80", "2026-06-01", null, "in")).andExpect(status().isOk());
	}

	@Test
	void editCannotOverdrawALinkedAccount() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "100");
		String b = newAccount(token, "B", "10");
		String goal = newGoal(token, "1000");
		String id = addEntry(token, goal, entry("CONTRIBUTION", "50", "2026-06-01", a, "x"));

		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "100.01", "2026-06-01", a, "x"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("A does not have enough balance for this change"));
		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "50", "2026-06-01", b, "x")).andExpect(status().isBadRequest());
		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "100", "2026-06-01", a, "x")).andExpect(status().isOk());
		send(get("/api/accounts/" + a), token, null).andExpect(jsonPath("$.balance").value(0.0));

		// Moving the entry to an account that can cover it frees the first one.
		send(put("/api/goals/" + goal + "/contributions/" + id), token,
				entry("CONTRIBUTION", "10", "2026-06-01", b, "x")).andExpect(status().isOk());
		send(get("/api/accounts/" + a), token, null).andExpect(jsonPath("$.balance").value(100.0));
		send(get("/api/accounts/" + b), token, null).andExpect(jsonPath("$.balance").value(0.0));
	}

	@Test
	void editValidatesInputAndOwnership() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String goal = newGoal(alice, "1000");
		String other = newGoal(alice, "1000");
		String id = addEntry(alice, goal, entry("CONTRIBUTION", "100", "2026-06-01", null, "x"));
		String path = "/api/goals/" + goal + "/contributions/" + id;

		send(put(path), alice, entry("CONTRIBUTION", "10", "2026-06-16", null, "x"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Date cannot be in the future"));
		send(put(path), alice, "{\"type\":\"CONTRIBUTION\",\"amount\":0}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.amount").exists());
		send(put(path), alice, entry("CONTRIBUTION", "10", "2026-06-01", "missing", "x")).andExpect(status().isNotFound());
		send(put("/api/goals/" + goal + "/contributions/nope"), alice,
				entry("CONTRIBUTION", "10", "2026-06-01", null, "x")).andExpect(status().isNotFound());
		send(put("/api/goals/" + other + "/contributions/" + id), alice,
				entry("CONTRIBUTION", "10", "2026-06-01", null, "x")).andExpect(status().isNotFound());
		send(put(path), bob, entry("CONTRIBUTION", "10", "2026-06-01", null, "x")).andExpect(status().isNotFound());
		send(get("/api/goals/" + goal), alice, null).andExpect(jsonPath("$.currentAmount").value(100.0));
	}
}
