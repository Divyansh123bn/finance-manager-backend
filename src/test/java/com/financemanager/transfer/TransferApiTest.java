package com.financemanager.transfer;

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
class TransferApiTest extends AbstractApiTest {

	private static String transfer(String from, String to, String amount) {
		return "{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to + "\",\"amount\":" + amount
				+ ",\"date\":\"2026-06-10\",\"description\":\" Rent split \"}";
	}

	private void assertBalance(String token, String accountId, double expected) throws Exception {
		send(get("/api/accounts/" + accountId), token, null).andExpect(jsonPath("$.balance").value(expected));
	}

	@Test
	void crudLifecycleMovesMoneyBetweenAccounts() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "1000");
		String b = newAccount(token, "B", "200");

		String id = idOf(send(post("/api/transfers"), token, transfer(a, b, "300"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.fromAccountId").value(a))
				.andExpect(jsonPath("$.amount").value(300.0))
				.andExpect(jsonPath("$.date").value("2026-06-10"))
				.andExpect(jsonPath("$.description").value("Rent split"))
				.andExpect(jsonPath("$.userId").doesNotExist()));
		assertBalance(token, a, 700.0);
		assertBalance(token, b, 500.0);
		send(get("/api/accounts"), token, null)
				.andExpect(jsonPath("$[?(@.name=='A')].balance").value(700.0))
				.andExpect(jsonPath("$[?(@.name=='B')].balance").value(500.0));

		send(get("/api/transfers"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/transfers/" + id), token, null).andExpect(jsonPath("$.id").value(id));

		// Editing excludes the transfer's own effect: all 1000 are available to it again.
		send(put("/api/transfers/" + id), token, transfer(a, b, "1000")).andExpect(status().isOk());
		assertBalance(token, a, 0.0);
		send(put("/api/transfers/" + id), token, transfer(a, b, "1000.01"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Insufficient balance. Available: 1000.00"));

		send(delete("/api/transfers/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/transfers/" + id), token, null).andExpect(status().isNotFound());
		assertBalance(token, a, 1000.0);
		assertBalance(token, b, 200.0);
	}

	@Test
	void validatesAccountsAndAmount() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "100");
		String b = newAccount(token, "B", "0");
		String archived = idOf(send(post("/api/accounts"), token,
				accountJson("Old", "50").replace("\"isActive\":true", "\"isActive\":false")));

		send(post("/api/transfers"), token, transfer(a, a, "10"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Source and destination must be different"));
		send(post("/api/transfers"), token, transfer(a, b, "100.01")).andExpect(status().isBadRequest());
		send(post("/api/transfers"), token, transfer(a, b, "100")).andExpect(status().isCreated());
		send(post("/api/transfers"), token, transfer(archived, b, "10")).andExpect(status().isBadRequest());
		send(post("/api/transfers"), token, transfer(b, archived, "10")).andExpect(status().isBadRequest());
		send(post("/api/transfers"), token, transfer(a, "missing", "10")).andExpect(status().isNotFound());

		send(post("/api/transfers"), token, "{\"fromAccountId\":\"\",\"toAccountId\":\"\",\"amount\":0}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.fromAccountId").exists())
				.andExpect(jsonPath("$.data.toAccountId").exists())
				.andExpect(jsonPath("$.data.amount").exists())
				.andExpect(jsonPath("$.data.date").exists());
		send(post("/api/transfers"), token, transfer(b, a, "1.005")).andExpect(status().isBadRequest());
	}

	@Test
	void usersCannotTouchEachOthersTransfersOrAccounts() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String a1 = newAccount(alice, "A1", "500");
		String a2 = newAccount(alice, "A2", "0");
		String b1 = newAccount(bob, "B1", "500");
		String id = idOf(send(post("/api/transfers"), alice, transfer(a1, a2, "100")));

		send(post("/api/transfers"), bob, transfer(b1, a2, "10")).andExpect(status().isNotFound());
		send(post("/api/transfers"), bob, transfer(a1, b1, "10")).andExpect(status().isNotFound());
		send(get("/api/transfers"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/transfers/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/transfers/" + id), bob, transfer(b1, a2, "1")).andExpect(status().isNotFound());
		send(delete("/api/transfers/" + id), bob, null).andExpect(status().isNotFound());
		assertBalance(bob, b1, 500.0);
		assertThat(transfers).hasSize(1);
	}

	@Test
	void accountsWithTransfersCannotBeDeleted() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "100");
		String b = newAccount(token, "B", "0");
		String id = idOf(send(post("/api/transfers"), token, transfer(a, b, "10")));

		send(delete("/api/accounts/" + a), token, null).andExpect(status().isConflict());
		send(delete("/api/accounts/" + b), token, null).andExpect(status().isConflict());

		send(delete("/api/transfers/" + id), token, null).andExpect(status().isNoContent());
		send(delete("/api/accounts/" + a), token, null).andExpect(status().isNoContent());
		send(delete("/api/accounts/" + b), token, null).andExpect(status().isNoContent());
	}

	@Test
	void balanceCombinesTransactionsTransfersAndGoalEntries() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "1000");
		String b = newAccount(token, "B", "0");
		send(post("/api/transactions"), token, transactionJson(a, "INCOME", "cat-salary", "2026-06-01", "400"));
		send(post("/api/transactions"), token, transactionJson(a, "EXPENSE", "cat-food", "2026-06-02", "150.25"));
		send(post("/api/transfers"), token, transfer(a, b, "250"));
		send(post("/api/transfers"), token, transfer(b, a, "50"));
		String goal = idOf(send(post("/api/goals"), token, "{\"name\":\"G\",\"targetAmount\":5000,"
				+ "\"targetDate\":\"2026-12-31\",\"category\":\"GENERAL\",\"priority\":\"LOW\"}"));
		send(post("/api/goals/" + goal + "/contributions"), token, entry("CONTRIBUTION", "100", a)).andExpect(status().isCreated());
		send(post("/api/goals/" + goal + "/contributions"), token, entry("WITHDRAWAL", "30", a)).andExpect(status().isCreated());

		// 1000 + 400 - 150.25 - 250 + 50 - 100 + 30 = 979.75 ; B: 250 - 50 = 200
		assertBalance(token, a, 979.75);
		assertBalance(token, b, 200.0);
	}

	@Test
	void goalContributionsCannotOverdrawAnAccountEmptiedByTransfers() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String a = newAccount(token, "A", "1000");
		String b = newAccount(token, "B", "0");
		send(post("/api/transfers"), token, transfer(a, b, "900"));
		String goal = idOf(send(post("/api/goals"), token, "{\"name\":\"G\",\"targetAmount\":5000,"
				+ "\"targetDate\":\"2026-12-31\",\"category\":\"GENERAL\",\"priority\":\"LOW\"}"));

		send(post("/api/goals/" + goal + "/contributions"), token, entry("CONTRIBUTION", "200", a))
				.andExpect(status().isBadRequest());
		send(post("/api/goals/" + goal + "/contributions"), token, entry("CONTRIBUTION", "100", a))
				.andExpect(status().isCreated());
	}

	private static String entry(String type, String amount, String accountId) {
		return "{\"type\":\"" + type + "\",\"amount\":" + amount + ",\"date\":\"2026-06-12\",\"accountId\":\""
				+ accountId + "\"}";
	}
}
