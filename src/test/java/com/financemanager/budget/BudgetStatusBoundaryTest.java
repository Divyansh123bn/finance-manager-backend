package com.financemanager.budget;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The status comes from the exact amounts, not from the rounded percentage shown to the user. */
class BudgetStatusBoundaryTest extends AbstractApiTest {

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}

	@Test
	void statusUsesExactAmounts() {
		// 100% and above is exceeded; the budget being used up exactly counts.
		assertThat(BudgetService.statusFor(bd("100"), bd("100"), 75)).isEqualTo(BudgetStatus.EXCEEDED);
		assertThat(BudgetService.statusFor(bd("100.01"), bd("100"), 75)).isEqualTo(BudgetStatus.EXCEEDED);
		// 99.9996% displays as 100.00 but is not exceeded.
		assertThat(BudgetService.statusFor(bd("99999.60"), bd("100000"), 75)).isEqualTo(BudgetStatus.WARNING);
		// Exactly the threshold warns (a floating-point 29/100*100 would give 28.999999999999996).
		assertThat(BudgetService.statusFor(bd("29"), bd("100"), 29)).isEqualTo(BudgetStatus.WARNING);
		assertThat(BudgetService.statusFor(bd("28.99"), bd("100"), 29)).isEqualTo(BudgetStatus.NORMAL);
		// 74.9999% displays as 75.00 but is below a 75% threshold.
		assertThat(BudgetService.statusFor(bd("7499.99"), bd("10000"), 75)).isEqualTo(BudgetStatus.NORMAL);
		assertThat(BudgetService.statusFor(bd("7500"), bd("10000"), 75)).isEqualTo(BudgetStatus.WARNING);
		assertThat(BudgetService.statusFor(bd("0"), bd("100"), 1)).isEqualTo(BudgetStatus.NORMAL);
		assertThat(BudgetService.statusFor(bd("1"), bd("100"), 1)).isEqualTo(BudgetStatus.WARNING);
		assertThat(BudgetService.statusFor(bd("50"), bd("100"), 100)).isEqualTo(BudgetStatus.NORMAL);
	}

	private String budget(String token, String amount, int threshold) throws Exception {
		return idOf(send(post("/api/budgets"), token, "{\"name\":\"Food\",\"categoryId\":\"cat-food\",\"amount\":" + amount
				+ ",\"period\":\"MONTHLY\",\"month\":3,\"year\":2026,\"alertThreshold\":" + threshold + "}")
				.andExpect(status().isCreated()));
	}

	private void spend(String token, String account, String amount) throws Exception {
		send(post("/api/transactions"), token, transactionJson(account, "EXPENSE", "cat-food", "2026-03-10", amount))
				.andExpect(status().isCreated());
	}

	@Test
	void nearHundredPercentIsNotReportedAsExceeded() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000000");
		String id = budget(token, "100000", 75);
		spend(token, account, "99999.60");

		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.utilizationPercent").value(100.0))
				.andExpect(jsonPath("$.status").value("WARNING"))
				.andExpect(jsonPath("$.overspent").value(0.0))
				.andExpect(jsonPath("$.remaining").value(0.4));

		spend(token, account, "0.40");
		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.status").value("EXCEEDED"))
				.andExpect(jsonPath("$.remaining").value(0.0))
				.andExpect(jsonPath("$.overspent").value(0.0));

		spend(token, account, "0.01");
		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.status").value("EXCEEDED"))
				.andExpect(jsonPath("$.overspent").value(0.01));
	}

	@Test
	void thresholdBoundaryIsExact() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000000");
		String id = budget(token, "10000", 75);
		spend(token, account, "7499.99");

		send(get("/api/budgets/" + id), token, null)
				.andExpect(jsonPath("$.utilizationPercent").value(75.0))
				.andExpect(jsonPath("$.status").value("NORMAL"));

		spend(token, account, "0.01");
		send(get("/api/budgets/" + id), token, null).andExpect(jsonPath("$.status").value("WARNING"));
	}

	@Test
	void onlyMonthlyAndYearlyPeriodsExist() throws Exception {
		String token = registerAndGetToken("a@example.com");
		send(post("/api/budgets"), token, "{\"name\":\"Trip\",\"categoryId\":\"cat-food\",\"amount\":500,"
				+ "\"period\":\"CUSTOM\",\"year\":2026,\"startDate\":\"2026-06-01\",\"endDate\":\"2026-06-30\"}")
				.andExpect(status().isBadRequest());
		send(post("/api/budgets"), token, "{\"name\":\"Trip\",\"categoryId\":\"cat-food\",\"amount\":500,"
				+ "\"period\":\"YEARLY\",\"month\":5,\"year\":2026}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.month").doesNotExist())
				.andExpect(jsonPath("$.startDate").value("2026-01-01"))
				.andExpect(jsonPath("$.endDate").value("2026-12-31"));
		send(post("/api/budgets"), token, "{\"name\":\"x\",\"categoryId\":\"cat-rent\",\"amount\":5,\"period\":\"MONTHLY\","
				+ "\"month\":2}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.year").exists());
	}
}
