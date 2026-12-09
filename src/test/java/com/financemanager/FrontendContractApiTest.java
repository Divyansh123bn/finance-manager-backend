package com.financemanager;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The exact request bodies the frontend builds (its own to...Payload functions, exported to
 * frontend-payloads.json) against the real controllers, and the field names its models read back.
 * Regenerate the file when a frontend payload builder changes.
 */
class FrontendContractApiTest extends AbstractApiTest {

	private static final String PAYLOADS = read("frontend-payloads.json");

	private static String read(String name) {
		try {
			return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private String token;
	private String expense;
	private String income;
	private String account;
	private String account2;

	private String payload(String key) {
		String json = JsonPath.parse((Object) JsonPath.read(PAYLOADS, "$." + key)).jsonString();
		return json.replace("@expense", expense).replace("@income", income)
				.replace("@account2", account2 == null ? "" : account2).replace("@account", account == null ? "" : account);
	}

	private String categoryId(String name) throws Exception {
		String body = send(get("/api/categories"), token, null).andReturn().getResponse().getContentAsString();
		List<String> ids = JsonPath.read(body, "$[?(@.name=='" + name + "')].id");
		return ids.get(0);
	}

	private String created(String path, String key, String... fields) throws Exception {
		ResultActions result = send(post(path), token, payload(key)).andExpect(status().isCreated());
		assertFields(result, fields);
		return idOf(result);
	}

	private void assertFields(ResultActions result, String... fields) throws Exception {
		Map<String, Object> body = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$");
		assertThat(body).containsKeys(fields);
	}

	private static final String[] TIMESTAMPS = {"createdAt", "updatedAt"};

	private static String[] with(String[] base, String... more) {
		String[] all = new String[base.length + more.length + TIMESTAMPS.length];
		System.arraycopy(base, 0, all, 0, base.length);
		System.arraycopy(more, 0, all, base.length, more.length);
		System.arraycopy(TIMESTAMPS, 0, all, base.length + more.length, TIMESTAMPS.length);
		return all;
	}

	@Test
	void everyFrontendPayloadIsAcceptedAndEveryFieldTheFrontendReadsIsReturned() throws Exception {
		token = registerAndGetToken("a@example.com");
		expense = categoryId("Food");
		income = categoryId("Salary");

		account = created("/api/accounts", "account", with(new String[] {"id", "name", "type", "openingBalance", "currency",
				"description", "isActive"}));
		account2 = created("/api/accounts", "account2", with(new String[] {"id", "name", "type", "isActive"}));
		send(get("/api/accounts/" + account), token, null)
				.andExpect(jsonPath("$.name").value("Savings")).andExpect(jsonPath("$.openingBalance").value(1500.5))
				.andExpect(jsonPath("$.isActive").value(true));

		String expenseTx = created("/api/transactions", "transactionExpense", with(new String[] {"id", "title", "amount", "type",
				"categoryId", "accountId", "date", "description", "status", "sourceKey"}));
		send(get("/api/transactions/" + expenseTx), token, null)
				.andExpect(jsonPath("$.title").value("Groceries")).andExpect(jsonPath("$.status").value("completed"));
		String incomeTx = created("/api/transactions", "transactionIncome", with(new String[] {"id", "type", "status"}));

		String transfer = created("/api/transfers", "transfer", with(new String[] {"id", "fromAccountId", "toAccountId", "amount",
				"date", "description"}));
		String monthly = created("/api/budgets", "budgetMonthly", with(new String[] {"id", "name", "categoryId", "amount", "period",
				"month", "year", "startDate", "endDate", "alertThreshold"}));
		send(get("/api/budgets/" + monthly), token, null)
				.andExpect(jsonPath("$.startDate").value("2026-06-01")).andExpect(jsonPath("$.endDate").value("2026-06-30"))
				.andExpect(jsonPath("$.alertThreshold").value(80));
		String yearly = created("/api/budgets", "budgetYearly", with(new String[] {"id", "month", "year"}));
		send(get("/api/budgets/" + yearly), token, null).andExpect(jsonPath("$.month").doesNotExist())
				.andExpect(jsonPath("$.startDate").value("2026-01-01"));

		String[] recurringFields = with(new String[] {"id", "title", "description", "amount", "type", "categoryId", "accountId",
				"frequency", "startDate", "endDate", "nextDueDate", "lastGeneratedDate", "status"});
		String recurringExpense = created("/api/recurring", "recurringExpense", recurringFields);
		String recurringIncome = created("/api/recurring", "recurringIncome", recurringFields);
		send(get("/api/recurring/" + recurringExpense), token, null)
				.andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.nextDueDate").value("2099-01-01"));

		String bill = created("/api/bills", "bill", with(new String[] {"id", "name", "amount", "categoryId", "accountId", "dueDate",
				"startDate", "frequency", "notes", "status", "paidDate", "displayStatus"}));

		String goal = created("/api/goals", "goalCreate", with(new String[] {"id", "name", "description", "targetAmount", "targetDate",
				"category", "priority", "status", "accountId", "completedDate", "currentAmount"}));
		send(get("/api/goals/" + goal), token, null).andExpect(jsonPath("$.currentAmount").value(250.0));
		send(get("/api/goals/contributions"), token, null).andExpect(jsonPath("$.length()").value(1));

		String[] entryFields = with(new String[] {"id", "goalId", "type", "amount", "date", "accountId", "notes", "requestId"});
		String entry = idOf(send(post("/api/goals/" + goal + "/contributions"), token, payload("contribution"))
				.andExpect(status().isCreated()).andDo(r -> assertFieldsOf(r.getResponse().getContentAsString(), entryFields)));
		String withdrawal = idOf(send(post("/api/goals/" + goal + "/contributions"), token, payload("withdrawal"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.accountId").doesNotExist()));

		String category = created("/api/categories", "category", with(new String[] {"id", "name", "type", "color"}));
		send(get("/api/categories/" + category), token, null).andExpect(jsonPath("$.name").value("Gifts"));

		// Updates use the same builders; archiving an account sends the account's own fields back.
		send(put("/api/accounts/" + account), token, payload("account")).andExpect(status().isOk());
		send(put("/api/transactions/" + expenseTx), token, payload("transactionExpense")).andExpect(status().isOk());
		send(put("/api/transactions/" + incomeTx), token, payload("transactionIncome")).andExpect(status().isOk());
		send(put("/api/transfers/" + transfer), token, payload("transfer")).andExpect(status().isOk());
		send(put("/api/budgets/" + monthly), token, payload("budgetMonthly")).andExpect(status().isOk());
		send(put("/api/recurring/" + recurringIncome), token, payload("recurringIncome")).andExpect(status().isOk());
		send(put("/api/bills/" + bill), token, payload("bill")).andExpect(status().isOk());
		send(put("/api/goals/" + goal), token, payload("goalUpdate")).andExpect(status().isOk())
				.andExpect(jsonPath("$.category").value("GENERAL")).andExpect(jsonPath("$.accountId").value(account));
		send(put("/api/goals/" + goal + "/contributions/" + entry), token, payload("contribution")).andExpect(status().isOk());
		send(put("/api/categories/" + category), token, payload("category")).andExpect(status().isOk());
		send(put("/api/goals/" + goal + "/status"), token, "{\"status\":\"PAUSED\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAUSED"));

		// Archiving sends the account's own fields back with isActive false.
		send(put("/api/accounts/" + account2), token, payload("account2").replace("\"isActive\":true", "\"isActive\":false"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));

		// Actions.
		send(post("/api/bills/" + bill + "/pay?dueDate=2026-07-10"), token, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.dueDate").value("2026-08-10"));
		send(post("/api/recurring/" + recurringExpense + "/pause"), token, null).andExpect(jsonPath("$.status").value("PAUSED"));
		send(post("/api/recurring/" + recurringExpense + "/resume"), token, null).andExpect(jsonPath("$.status").value("ACTIVE"));
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").isNumber());

		// Settings round trip in the frontend's shape.
		send(put("/api/settings"), token, payload("settings")).andExpect(status().isOk())
				.andExpect(jsonPath("$.profile.fullName").value("Asha"));
		send(get("/api/settings"), token, null)
				.andExpect(jsonPath("$.regional.weekStartsOn").value(0)).andExpect(jsonPath("$.preferences.landingPage").value("/budgets"))
				.andExpect(jsonPath("$.notifications.recurringReminders").value(true));

		// Backup: what export returns imports again, and delete calls match the frontend's routes.
		String export = send(get("/api/data/export"), token, null).andReturn().getResponse().getContentAsString();
		String other = registerAndGetToken("b@example.com");
		send(post("/api/data/import"), other, export).andExpect(status().isOk());
		send(delete("/api/goals/" + goal + "/contributions/" + withdrawal), token, null).andExpect(status().isNoContent());
		send(delete("/api/transfers/" + transfer), token, null).andExpect(status().isNoContent());
		send(delete("/api/data"), token, null).andExpect(status().isNoContent());
	}

	private static void assertFieldsOf(String body, String... fields) {
		Map<String, Object> map = JsonPath.read(body, "$");
		assertThat(map).containsKeys(fields);
	}
}
