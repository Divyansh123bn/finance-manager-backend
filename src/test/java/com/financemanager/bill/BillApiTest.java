package com.financemanager.bill;

import com.financemanager.AbstractApiTest;
import com.financemanager.transaction.Transaction;
import com.financemanager.transaction.TransactionType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Today" in these tests is 2026-06-15 (see TestClockConfig). */
class BillApiTest extends AbstractApiTest {

	private static String bill(String accountId, String name, String dueDate, String frequency) {
		return "{\"name\":\"" + name + "\",\"amount\":1200.00,\"categoryId\":\"cat-utilities\",\"accountId\":\""
				+ accountId + "\",\"dueDate\":\"" + dueDate + "\",\"frequency\":\"" + frequency
				+ "\",\"notes\":\"Monthly\"}";
	}

	@Test
	void crudLifecycle() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");

		String id = idOf(send(post("/api/bills"), token, bill(account, "Electricity", "2026-07-30", "MONTHLY"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Electricity"))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.displayStatus").value("UPCOMING"))
				.andExpect(jsonPath("$.startDate").value("2026-07-30"))
				.andExpect(jsonPath("$.userId").doesNotExist()));

		send(get("/api/bills"), token, null).andExpect(jsonPath("$.length()").value(1));
		send(get("/api/bills/" + id), token, null).andExpect(jsonPath("$.id").value(id));
		send(put("/api/bills/" + id), token, bill(account, "Power", "2026-06-20", "QUARTERLY"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Power"))
				.andExpect(jsonPath("$.frequency").value("QUARTERLY"))
				.andExpect(jsonPath("$.displayStatus").value("DUE_SOON"));
		send(delete("/api/bills/" + id), token, null).andExpect(status().isNoContent());
		send(get("/api/bills/" + id), token, null).andExpect(status().isNotFound());
	}

	@Test
	void derivesUpcomingDueSoonAndOverdueAndListsThem() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		send(post("/api/bills"), token, bill(account, "Later", "2026-08-01", "ONE_TIME"));
		send(post("/api/bills"), token, bill(account, "Soon", "2026-06-22", "ONE_TIME"));
		send(post("/api/bills"), token, bill(account, "Today", "2026-06-15", "ONE_TIME"));
		send(post("/api/bills"), token, bill(account, "Late", "2026-06-14", "ONE_TIME"));
		send(post("/api/bills"), token, bill(account, "Later still", "2026-06-01", "ONE_TIME"));

		send(get("/api/bills/upcoming"), token, null)
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].name").value("Today"))
				.andExpect(jsonPath("$[0].displayStatus").value("DUE_SOON"))
				.andExpect(jsonPath("$[1].name").value("Soon"))
				.andExpect(jsonPath("$[2].displayStatus").value("UPCOMING"));
		send(get("/api/bills/overdue"), token, null)
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].name").value("Later still"))
				.andExpect(jsonPath("$[0].displayStatus").value("OVERDUE"))
				.andExpect(jsonPath("$[1].name").value("Late"));

		clock.setDate(LocalDate.of(2026, 6, 16));
		send(get("/api/bills/overdue"), token, null).andExpect(jsonPath("$.length()").value(3));
	}

	@Test
	void payingAOneTimeBillCreatesAnExpenseAndMarksItPaid() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = idOf(send(post("/api/bills"), token, bill(account, "Internet", "2026-06-10", "ONE_TIME")));

		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"))
				.andExpect(jsonPath("$.displayStatus").value("PAID"))
				.andExpect(jsonPath("$.paidDate").value("2026-06-15"));

		assertThat(transactions.values()).hasSize(1).first().satisfies((Transaction t) -> {
			assertThat(t.getType()).isEqualTo(TransactionType.EXPENSE);
			assertThat(t.getAmount()).isEqualByComparingTo("1200.00");
			assertThat(t.getAccountId()).isEqualTo(account);
			assertThat(t.getDate()).isEqualTo(LocalDate.of(2026, 6, 15));
			assertThat(t.getSourceKey()).isEqualTo("bill:" + id + ":2026-06-10");
			assertThat(t.getUserId()).isEqualTo(bills.get(id).getUserId());
		});

		send(post("/api/bills/" + id + "/pay"), token, null).andExpect(status().isConflict());
		assertThat(transactions).hasSize(1);
		send(get("/api/bills/overdue"), token, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/bills/upcoming"), token, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/bills/" + id + "/payments"), token, null)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].title").value("Internet"));
	}

	@Test
	void payingARecurringBillMovesToTheNextDueDateAndKeepsHistory() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = idOf(send(post("/api/bills"), token, bill(account, "Rent", "2026-05-31", "MONTHLY")));

		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.dueDate").value("2026-06-30"))
				.andExpect(jsonPath("$.startDate").value("2026-05-31"))
				.andExpect(jsonPath("$.displayStatus").value("UPCOMING"));
		clock.setDate(LocalDate.of(2026, 7, 1));
		send(post("/api/bills/" + id + "/pay"), token, null).andExpect(jsonPath("$.dueDate").value("2026-07-31"));

		send(get("/api/bills/" + id + "/payments"), token, null)
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].date").value("2026-07-01"))
				.andExpect(jsonPath("$[1].sourceKey").value("bill:" + id + ":2026-05-31"));
	}

	@Test
	void payingIsIdempotentWhenThePaymentWasAlreadyRecorded() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = idOf(send(post("/api/bills"), token, bill(account, "Phone", "2026-06-10", "ONE_TIME")));
		Transaction recorded = new Transaction();
		recorded.setId("recorded");
		recorded.setUserId(bills.get(id).getUserId());
		recorded.setSourceKey("bill:" + id + ":2026-06-10");
		recorded.setDate(LocalDate.of(2026, 6, 10));
		transactions.put("recorded", recorded);

		send(post("/api/bills/" + id + "/pay"), token, null).andExpect(jsonPath("$.status").value("PAID"));
		assertThat(transactions).hasSize(1);
	}

	@Test
	void cannotPayFromAnArchivedAccount() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String id = idOf(send(post("/api/bills"), token, bill(account, "Phone", "2026-06-10", "ONE_TIME")));
		send(put("/api/accounts/" + account), token, accountJson("Main").replace("\"isActive\":true", "\"isActive\":false"));

		send(post("/api/bills/" + id + "/pay"), token, null).andExpect(status().isBadRequest());
		assertThat(transactions).isEmpty();
		assertThat(bills.get(id).getStatus()).isEqualTo(BillPaymentState.PENDING);
	}

	@Test
	void validationFailures() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");

		send(post("/api/bills"), token, "{\"name\":\"\",\"amount\":0,\"categoryId\":\"\",\"accountId\":\"\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.name").exists())
				.andExpect(jsonPath("$.data.amount").exists())
				.andExpect(jsonPath("$.data.categoryId").exists())
				.andExpect(jsonPath("$.data.accountId").exists())
				.andExpect(jsonPath("$.data.dueDate").exists())
				.andExpect(jsonPath("$.data.frequency").exists());
		send(post("/api/bills"), token, bill(account, "x", "2026-06-10", "DAILY")).andExpect(status().isBadRequest());
	}

	@Test
	void usersCannotAccessEachOthersBills() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String aliceAccount = newAccount(alice, "Alice account");
		String bobAccount = newAccount(bob, "Bob account");
		String id = idOf(send(post("/api/bills"), alice, bill(aliceAccount, "Water", "2026-06-10", "ONE_TIME")));

		send(post("/api/bills"), bob, bill(aliceAccount, "Water", "2026-06-10", "ONE_TIME")).andExpect(status().isNotFound());
		send(get("/api/bills"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/bills/overdue"), bob, null).andExpect(jsonPath("$.length()").value(0));
		send(get("/api/bills/" + id), bob, null).andExpect(status().isNotFound());
		send(put("/api/bills/" + id), bob, bill(bobAccount, "Mine", "2026-06-10", "ONE_TIME")).andExpect(status().isNotFound());
		send(delete("/api/bills/" + id), bob, null).andExpect(status().isNotFound());
		send(post("/api/bills/" + id + "/pay"), bob, null).andExpect(status().isNotFound());
		send(get("/api/bills/" + id + "/payments"), bob, null).andExpect(status().isNotFound());

		assertThat(transactions).isEmpty();
		assertThat(bills.get(id).getStatus()).isEqualTo(BillPaymentState.PENDING);
	}
}
