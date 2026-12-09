package com.financemanager.data;

import com.financemanager.AbstractApiTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Backups written by the old localStorage frontend (generated from the pre-backend code with its own sample data
 * plus a transfer, an archived account, a withdrawal and a custom profile) must import into the backend and give
 * the same account balances the old frontend calculated.
 */
class OldFrontendBackupImportTest extends AbstractApiTest {

	private static String read(String name) throws Exception {
		return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
	}

	/** opening + income - expenses + transfers in - out - goal contributions + goal withdrawals, per account name. */
	private static Map<String, BigDecimal> expectedBalances(String backup) {
		Map<String, BigDecimal> byId = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		List<Map<String, Object>> accountList = JsonPath.read(backup, "$.data.accounts");
		for (Map<String, Object> a : accountList) {
			byId.put((String) a.get("id"), new BigDecimal(a.get("openingBalance").toString()));
			names.put((String) a.get("id"), (String) a.get("name"));
		}
		List<Map<String, Object>> txs = JsonPath.read(backup, "$.data.transactions");
		for (Map<String, Object> t : txs) {
			BigDecimal amount = new BigDecimal(t.get("amount").toString());
			byId.merge((String) t.get("accountId"), "INCOME".equals(t.get("type")) ? amount : amount.negate(), BigDecimal::add);
		}
		List<Map<String, Object>> transfers = JsonPath.read(backup, "$.data.transfers");
		for (Map<String, Object> t : transfers) {
			BigDecimal amount = new BigDecimal(t.get("amount").toString());
			byId.merge((String) t.get("fromAccountId"), amount.negate(), BigDecimal::add);
			byId.merge((String) t.get("toAccountId"), amount, BigDecimal::add);
		}
		List<Map<String, Object>> entries = JsonPath.read(backup, "$.data.contributions");
		for (Map<String, Object> e : entries) {
			if (e.get("accountId") == null) {
				continue;
			}
			BigDecimal amount = new BigDecimal(e.get("amount").toString());
			byId.merge((String) e.get("accountId"), "CONTRIBUTION".equals(e.get("type")) ? amount.negate() : amount, BigDecimal::add);
		}
		Map<String, BigDecimal> byName = new HashMap<>();
		byId.forEach((id, balance) -> byName.put(names.get(id), balance));
		return byName;
	}

	@Test
	void importsAnOldBackupWithTheSameBalancesAndTheCustomSettings() throws Exception {
		String backup = read("old-frontend-backup.json");
		String token = registerAndGetToken("a@example.com");

		send(post("/api/data/import"), token, backup).andExpect(status().isOk())
				.andExpect(jsonPath("$.categories").value(9))
				.andExpect(jsonPath("$.accounts").value(4))
				.andExpect(jsonPath("$.transactions").value(114))
				.andExpect(jsonPath("$.transfers").value(1))
				.andExpect(jsonPath("$.budgets").value(6))
				.andExpect(jsonPath("$.recurring").value(3))
				.andExpect(jsonPath("$.bills").value(4))
				.andExpect(jsonPath("$.goals").value(3))
				.andExpect(jsonPath("$.contributions").value(7));

		String accounts = send(get("/api/accounts"), token, null).andReturn().getResponse().getContentAsString();
		Map<String, BigDecimal> expected = expectedBalances(backup);
		List<Map<String, Object>> list = JsonPath.read(accounts, "$");
		assertThat(list).hasSize(expected.size());
		for (Map<String, Object> account : list) {
			assertThat(new BigDecimal(account.get("balance").toString()))
					.as((String) account.get("name")).isEqualByComparingTo(expected.get((String) account.get("name")));
		}
		assertThat(list).anySatisfy(a -> {
			assertThat(a.get("name")).isEqualTo("Cash in Hand");
			assertThat(a.get("isActive")).isEqualTo(false);
		});

		send(get("/api/settings"), token, null)
				.andExpect(jsonPath("$.profile.fullName").value("Asha Rao"))
				.andExpect(jsonPath("$.profile.phone").value("+91 98765 43210"))
				.andExpect(jsonPath("$.regional.currency").value("USD"))
				.andExpect(jsonPath("$.regional.dateFormat").value("YYYY-MM-DD"));
		send(get("/api/goals"), token, null).andExpect(jsonPath("$.length()").value(3));
		send(get("/api/budgets"), token, null).andExpect(jsonPath("$.length()").value(6));
	}

	@Test
	void importsAFreshInstallBackupWhoseProfileIsBlank() throws Exception {
		String token = registerAndGetToken("a@example.com");

		send(post("/api/data/import"), token, read("old-frontend-backup-fresh.json")).andExpect(status().isOk());

		// A blank profile name falls back to the account's own details instead of rejecting the file.
		send(get("/api/settings"), token, null)
				.andExpect(jsonPath("$.profile.fullName").value("Test User"))
				.andExpect(jsonPath("$.regional.currency").value("INR"));
	}
}
