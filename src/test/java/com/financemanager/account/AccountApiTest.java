package com.financemanager.account;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountApiTest extends AbstractApiTest {

	@Test
	void crudLifecycle() throws Exception {
		String token = registerAndGetToken("a@example.com");

		String id = idOf(send(post("/api/accounts"), token, accountJson("Savings"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Savings"))
				.andExpect(jsonPath("$.type").value("BANK"))
				.andExpect(jsonPath("$.openingBalance").value(1000.50))
				.andExpect(jsonPath("$.isActive").value(true))
				.andExpect(jsonPath("$.userId").doesNotExist()));

		send(get("/api/accounts"), token, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/accounts/" + id), token, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

		send(put("/api/accounts/" + id), token, accountJson("Savings 2").replace("\"isActive\":true", "\"isActive\":false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Savings 2"))
				.andExpect(jsonPath("$.isActive").value(false));

		send(delete("/api/accounts/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/accounts/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void validationAndDuplicateNames() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/accounts"), token,
				"{\"name\":\"\",\"type\":\"BANK\",\"openingBalance\":-5,\"currency\":\"USD\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.openingBalance").exists())
				.andExpect(jsonPath("$.data.currency").exists());

		send(post("/api/accounts"), token, accountJson("Wallet")).andExpect(status().isCreated());
		send(post("/api/accounts"), token, accountJson("wallet")).andExpect(status().isConflict());
	}

	@Test
	void invalidAccountTypeIsBadRequest() throws Exception {
		String token = registerAndGetToken("a@example.com");
		send(post("/api/accounts"), token, accountJson("X").replace("BANK", "CRYPTO"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void ownerComesFromTokenNotRequestBody() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = idOf(send(post("/api/accounts"), token,
				accountJson("Mine").replace("{", "{\"userId\":\"someone-else\",")));

		assertThat(accounts.get(id).getUserId()).isNotEqualTo("someone-else").isNotNull();
	}

	@Test
	void usersCannotAccessEachOthersAccounts() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String id = idOf(send(post("/api/accounts"), alice, accountJson("Alice account")));

		send(get("/api/accounts"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/accounts/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/accounts/" + id), bob, accountJson("Hijacked")).andExpect(status().isNotFound());
		send(delete("/api/accounts/" + id), bob, null).andExpect(status().isNotFound());

		assertThat(accounts.get(id).getName()).isEqualTo("Alice account");
		send(post("/api/accounts"), bob, accountJson("Alice account")).andExpect(status().isCreated());
	}

	@Test
	void accountWithTransactionsCannotBeDeleted() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String id = idOf(send(post("/api/accounts"), token, accountJson("Main")));
		send(post("/api/transactions"), token, transactionJson(id, "EXPENSE", "cat-food", "2026-01-10"))
				.andExpect(status().isCreated());

		send(delete("/api/accounts/" + id), token, null).andExpect(status().isConflict());
	}
}
