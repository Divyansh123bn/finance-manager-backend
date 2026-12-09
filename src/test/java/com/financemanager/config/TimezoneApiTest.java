package com.financemanager.config;

import com.financemanager.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * "Today" is the calendar date in the application time zone. The moment used here, 2026-06-14T20:00Z, is still
 * June 14 in UTC but already 01:30 on June 15 in Asia/Kolkata.
 */
class TimezoneApiTest extends AbstractApiTest {

	private static final Instant MOMENT = Instant.parse("2026-06-14T20:00:00Z");
	private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

	@Autowired
	private Environment environment;

	private static String bill(String accountId, String dueDate) {
		return "{\"name\":\"Power\",\"amount\":100,\"categoryId\":\"cat-utilities\",\"accountId\":\"" + accountId
				+ "\",\"dueDate\":\"" + dueDate + "\",\"frequency\":\"ONE_TIME\"}";
	}

	@Test
	void theApplicationTimezoneIsConfiguredExplicitly() {
		assertThat(environment.getProperty("app.timezone")).isEqualTo("Asia/Kolkata");
		assertThat(new ClockConfig().clock("Asia/Kolkata").getZone()).isEqualTo(IST);
		assertThat(new ClockConfig().clock("UTC").getZone()).isEqualTo(ZoneId.of("UTC"));
		assertThatThrownBy(() -> new ClockConfig().clock("Mars/Olympus")).isInstanceOf(DateTimeException.class);
	}

	@Test
	void billStatusFollowsTheApplicationDateNotUtc() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		String yesterdayIst = idOf(send(post("/api/bills"), token, bill(account, "2026-06-14")));
		String todayIst = idOf(send(post("/api/bills"), token, bill(account, "2026-06-15")));

		clock.setMoment(MOMENT, ZoneOffset.UTC);
		send(get("/api/bills/" + yesterdayIst), token, null).andExpect(jsonPath("$.displayStatus").value("DUE_SOON"));

		clock.setMoment(MOMENT, IST);
		send(get("/api/bills/" + yesterdayIst), token, null).andExpect(jsonPath("$.displayStatus").value("OVERDUE"));
		send(get("/api/bills/" + todayIst), token, null).andExpect(jsonPath("$.displayStatus").value("DUE_SOON"));
		send(get("/api/bills/overdue"), token, null).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void paymentDateAndGoalDatesUseTheApplicationDate() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main", "1000");
		String id = idOf(send(post("/api/bills"), token, bill(account, "2026-06-14")));
		String goal = idOf(send(post("/api/goals"), token, "{\"name\":\"G\",\"targetAmount\":1000,"
				+ "\"targetDate\":\"2026-12-31\",\"category\":\"GENERAL\",\"priority\":\"LOW\"}"));
		String contribution = "{\"type\":\"CONTRIBUTION\",\"amount\":10,\"date\":\"2026-06-15\"}";

		clock.setMoment(MOMENT, ZoneOffset.UTC);
		send(post("/api/goals/" + goal + "/contributions"), token, contribution).andExpect(status().isBadRequest());

		clock.setMoment(MOMENT, IST);
		send(post("/api/goals/" + goal + "/contributions"), token, contribution).andExpect(status().isCreated());
		send(post("/api/bills/" + id + "/pay"), token, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.paidDate").value("2026-06-15"));
		assertThat(transactions.values()).anySatisfy(t -> assertThat(t.getDate()).isEqualTo(LocalDate.of(2026, 6, 15)));
	}

	@Test
	void recurringGenerationUsesTheApplicationDate() throws Exception {
		String token = registerAndGetToken("a@example.com");
		String account = newAccount(token, "Main");
		clock.setDate(LocalDate.of(2026, 1, 1));
		send(post("/api/recurring"), token, "{\"type\":\"EXPENSE\",\"title\":\"Rent\",\"amount\":5,"
				+ "\"categoryId\":\"cat-rent\",\"accountId\":\"" + account
				+ "\",\"frequency\":\"MONTHLY\",\"startDate\":\"2026-06-15\"}").andExpect(status().isCreated());

		clock.setMoment(MOMENT, ZoneOffset.UTC);
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(0));
		clock.setMoment(MOMENT, IST);
		send(post("/api/recurring/process"), token, null).andExpect(jsonPath("$.created").value(1));
	}

	@Test
	void storedDatesDoNotDependOnTheJvmDefaultZone() {
		TimeZone original = TimeZone.getDefault();
		MongoDateConfig.LocalDateToDate write = new MongoDateConfig.LocalDateToDate(IST);
		MongoDateConfig.DateToLocalDate read = new MongoDateConfig.DateToLocalDate(IST);
		try {
			for (String jvmZone : new String[] {"UTC", "America/Los_Angeles", "Pacific/Auckland"}) {
				TimeZone.setDefault(TimeZone.getTimeZone(jvmZone));
				Date stored = write.convert(LocalDate.of(2026, 6, 15));
				assertThat(stored.toInstant()).isEqualTo(Instant.parse("2026-06-14T18:30:00Z"));
				assertThat(read.convert(stored)).isEqualTo(LocalDate.of(2026, 6, 15));
			}
		} finally {
			TimeZone.setDefault(original);
		}
	}
}
