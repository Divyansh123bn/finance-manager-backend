package com.financemanager.transaction;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionApiTest extends AbstractApiTest {

	private String createAccount(String token, String name) throws Exception {
		return idOf(send(post("/api/accounts"), token, accountJson(name)));
	}

	@Test
	void crudLifecycle() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String accountId = createAccount(token, "Main");

		String id = idOf(send(post("/api/transactions"), token, transactionJson(accountId, "EXPENSE", "cat-food", "2026-03-05"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("Groceries"))
				.andExpect(jsonPath("$.amount").value(250.75))
				.andExpect(jsonPath("$.type").value("EXPENSE"))
				.andExpect(jsonPath("$.date").value("2026-03-05"))
				.andExpect(jsonPath("$.status").value("completed"))
				.andExpect(jsonPath("$.userId").doesNotExist()));

		send(get("/api/transactions/" + id), token, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.categoryId").value("cat-food"));

		send(put("/api/transactions/" + id), token,
				transactionJson(accountId, "INCOME", "cat-salary", "2026-03-06").replace("Groceries", "Salary")
						.replace("\"description\"", "\"status\":\"pending\",\"description\""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Salary"))
				.andExpect(jsonPath("$.type").value("INCOME"))
				.andExpect(jsonPath("$.status").value("pending"));

		send(delete("/api/transactions/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/transactions/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void validationErrors() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/transactions"), token,
				"{\"type\":\"EXPENSE\",\"title\":\"\",\"amount\":0,\"categoryId\":\"\",\"accountId\":\"\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.title").exists())
				.andExpect(jsonPath("$.data.amount").exists())
				.andExpect(jsonPath("$.data.categoryId").exists())
				.andExpect(jsonPath("$.data.accountId").exists())
				.andExpect(jsonPath("$.data.date").exists());
	}

	@Test
	void filtersByTypeAccountCategoryAndDateRange() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String main = createAccount(token, "Main");
		String cash = createAccount(token, "Cash");
		send(post("/api/transactions"), token, transactionJson(main, "EXPENSE", "cat-food", "2026-01-10"));
		send(post("/api/transactions"), token, transactionJson(main, "INCOME", "cat-salary", "2026-02-01"));
		send(post("/api/transactions"), token, transactionJson(cash, "EXPENSE", "cat-rent", "2026-03-15"));

		send(get("/api/transactions"), token, null).andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].date").value("2026-03-15"));
		send(get("/api/transactions?type=EXPENSE"), token, null).andExpect(jsonPath("$.length()").value(2));
		send(get("/api/transactions?accountId=" + cash), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/transactions?categoryId=cat-salary"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/transactions?dateFrom=2026-02-01&dateTo=2026-03-01"), token, null)
				.andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].type").value("INCOME"));
		send(get("/api/transactions?type=EXPENSE&dateFrom=2026-02-01"), token, null)
				.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void invalidFiltersAreBadRequests() throws Exception {
		String token = registerAndGetToken("a@example.com");
		send(get("/api/transactions?dateFrom=2026-05-01&dateTo=2026-01-01"), token, null)
				.andExpect(status().isBadRequest());
		send(get("/api/transactions?type=NOPE"), token, null).andExpect(status().isBadRequest());
		send(get("/api/transactions?dateFrom=yesterday"), token, null).andExpect(status().isBadRequest());
	}

	@Test
	void cannotUseAnotherUsersAccount() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = createAccount(alice, "Alice account");

		send(post("/api/transactions"), bob, transactionJson(aliceAccount, "EXPENSE", "cat-food", "2026-01-10"))
				.andExpect(status().isNotFound());
		assertThat(transactions).isEmpty();
	}

	@Test
	void usersCannotAccessEachOthersTransactions() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = createAccount(alice, "Alice account");
		String bobAccount = createAccount(bob, "Bob account");
		String id = idOf(send(post("/api/transactions"), alice,
				transactionJson(aliceAccount, "EXPENSE", "cat-food", "2026-01-10")));

		send(get("/api/transactions"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/transactions/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/transactions/" + id), bob,
				transactionJson(bobAccount, "EXPENSE", "cat-food", "2026-01-11")).andExpect(status().isNotFound());
		send(delete("/api/transactions/" + id), bob, null).andExpect(status().isNotFound());

		assertThat(transactions.get(id).getDate().toString()).isEqualTo("2026-01-10");
		send(get("/api/transactions/" + id), alice, null).andExpect(status().isOk());
	}

	@Test
	void updateCannotMoveTransactionToAnotherUsersAccount() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = createAccount(alice, "Alice account");
		String bobAccount = createAccount(bob, "Bob account");
		String id = idOf(send(post("/api/transactions"), alice,
				transactionJson(aliceAccount, "EXPENSE", "cat-food", "2026-01-10")));

		send(put("/api/transactions/" + id), alice, transactionJson(bobAccount, "EXPENSE", "cat-food", "2026-01-10"))
				.andExpect(status().isNotFound());
		assertThat(transactions.get(id).getAccountId()).isEqualTo(aliceAccount);
	}
}
