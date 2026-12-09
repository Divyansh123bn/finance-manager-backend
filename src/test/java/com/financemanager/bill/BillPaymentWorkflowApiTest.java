package com.financemanager.bill;

import com.financemanager.AbstractApiTest;
import com.financemanager.transaction.Transaction;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/bills/{id}/pay is the only payment workflow. "Today" is 2026-06-15 (see TestClockConfig). */
class BillPaymentWorkflowApiTest extends AbstractApiTest {

	private static String bill(String accountId, String dueDate, String frequency) {
		return "{\"name\":\"Power\",\"amount\":300.00,\"categoryId\":\"cat-utilities\",\"accountId\":\"" + accountId
				+ "\",\"dueDate\":\"" + dueDate + "\",\"frequency\":\"" + frequency + "\"}";
	}

	private List<Transaction> payments() {
		return transactions.values().stream().filter(t -> t.getSourceKey() != null).toList();
	}

	private void assertBalance(String token, String account, double expected) throws Exception {
		send(get("/api/accounts/" + account), token, null).andExpect(jsonPath("$.balance").value(expected));
	}

	@Test
	void doubleSubmitOfTheSameCyclePaysOnce() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-20", "MONTHLY")));

		send(post("/api/bills/" + id + "/pay?dueDate=2026-06-20"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dueDate").value("2026-07-20"))
				.andExpect(jsonPath("$.status").value("PENDING"));
		send(post("/api/bills/" + id + "/pay?dueDate=2026-06-20"), token, null)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This bill cycle was already paid or the bill has changed"));

		assertThat(payments()).hasSize(1);
		assertThat(payments().get(0).getSourceKey()).isEqualTo("bill:" + id + ":2026-06-20");
		assertThat(payments().get(0).getDate()).isEqualTo(LocalDate.of(2026, 6, 15));
		assertBalance(token, account, 700.0);
		send(get("/api/bills/" + id), token, null).andExpect(jsonPath("$.dueDate").value("2026-07-20"));
		send(get("/api/bills/" + id + "/payments"), token, null).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void oneTimeBillCanOnlyBePaidOnce() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-10", "ONE_TIME")));

		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"))
				.andExpect(jsonPath("$.paidDate").value("2026-06-15"))
				.andExpect(jsonPath("$.displayStatus").value("PAID"));
		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("This bill is already paid"));
		assertThat(payments()).hasSize(1);
		assertBalance(token, account, 700.0);
	}

	@Test
	void aStaleOrWrongCycleIsRejectedWithoutPaying() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-20", "MONTHLY")));

		send(post("/api/bills/" + id + "/pay?dueDate=2026-05-20"), token, null).andExpect(status().isConflict());
		send(post("/api/bills/" + id + "/pay?dueDate=2026-07-20"), token, null).andExpect(status().isConflict());
		send(post("/api/bills/" + id + "/pay?dueDate=not-a-date"), token, null).andExpect(status().isBadRequest());
		assertThat(payments()).isEmpty();
		assertBalance(token, account, 1000.0);
		send(get("/api/bills/" + id), token, null).andExpect(jsonPath("$.dueDate").value("2026-06-20"));
	}

	@Test
	void aRequestThatLosesTheRaceDoesNotAdvanceTheBillAgain() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-20", "MONTHLY")));
		// Another request advanced the bill between our checks and our write.
		when(billRepository.applyPayment(anyString(), anyString(), any(LocalDate.class), any(), any())).thenReturn(false);

		send(post("/api/bills/" + id + "/pay"), token, null).andExpect(status().isConflict());
		assertThat(bills.get(id).getDueDate()).isEqualTo(LocalDate.of(2026, 6, 20));
		assertThat(payments()).hasSize(1);
	}

	@Test
	void retryAfterACrashBetweenPaymentAndBillUpdateFinishesWithoutASecondPayment() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-20", "MONTHLY")));
		Transaction recorded = new Transaction();
		recorded.setId("recorded");
		recorded.setUserId(bills.get(id).getUserId());
		recorded.setAccountId(account);
		recorded.setDate(LocalDate.of(2026, 6, 15));
		recorded.setSourceKey("bill:" + id + ":2026-06-20");
		transactions.put("recorded", recorded);

		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.dueDate").value("2026-07-20"));
		assertThat(payments()).hasSize(1);
	}

	@Test
	void archivedAccountAndOtherUsersCannotPay() throws Exception {
		String alice = registerAndGetToken("alice@example.com");
		String bob = registerAndGetToken("bob@example.com");
		String account = newAccount(alice, "Main", "1000");
		String id = idOf(send(post("/api/bills"), alice, bill(account, "2026-06-20", "MONTHLY")));

		send(post("/api/bills/" + id + "/pay"), bob, null).andExpect(status().isNotFound());
		send(put("/api/accounts/" + account), alice,
				accountJson("Main", "1000").replace("\"isActive\":true", "\"isActive\":false")).andExpect(status().isOk());
		send(post("/api/bills/" + id + "/pay"), alice, null).andExpect(status().isBadRequest());
		assertThat(payments()).isEmpty();
	}
}
