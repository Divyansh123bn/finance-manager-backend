package com.financemanager.recurring;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RecurrenceCalculatorTest {

	private static LocalDate d(String iso) {
		return LocalDate.parse(iso);
	}

	@Test
	void occurrencesAreComputedFromTheStartDateWithoutDrift() {
		LocalDate start = d("2026-01-31");
		assertThat(RecurrenceCalculator.occurrenceDate(start, Frequency.MONTHLY, 1)).isEqualTo(d("2026-02-28"));
		assertThat(RecurrenceCalculator.occurrenceDate(start, Frequency.MONTHLY, 2)).isEqualTo(d("2026-03-31"));
		assertThat(RecurrenceCalculator.occurrenceDate(start, Frequency.QUARTERLY, 1)).isEqualTo(d("2026-04-30"));
		assertThat(RecurrenceCalculator.occurrenceDate(d("2026-01-01"), Frequency.DAILY, 10)).isEqualTo(d("2026-01-11"));
		assertThat(RecurrenceCalculator.occurrenceDate(d("2026-01-01"), Frequency.WEEKLY, 2)).isEqualTo(d("2026-01-15"));
		assertThat(RecurrenceCalculator.occurrenceDate(d("2024-02-29"), Frequency.YEARLY, 1)).isEqualTo(d("2025-02-28"));
	}

	@Test
	void firstOccurrenceAfterSkipsTheGivenDate() {
		assertThat(RecurrenceCalculator.firstOccurrenceAfter(d("2026-01-15"), Frequency.MONTHLY, d("2026-03-15")))
				.isEqualTo(d("2026-04-15"));
		assertThat(RecurrenceCalculator.firstOccurrenceOnOrAfter(d("2026-01-15"), Frequency.MONTHLY, d("2026-03-15")))
				.isEqualTo(d("2026-03-15"));
		assertThat(RecurrenceCalculator.firstOccurrenceOnOrAfter(d("2026-01-15"), Frequency.MONTHLY, d("2026-03-16")))
				.isEqualTo(d("2026-04-15"));
	}

	@Test
	void scheduleCompletesOncePastTheEndDate() {
		var first = RecurrenceCalculator.computeSchedule(d("2026-05-15"), d("2026-06-30"), Frequency.MONTHLY, null);
		assertThat(first.nextDueDate()).isEqualTo(d("2026-05-15"));
		assertThat(first.status()).isEqualTo(RecurringStatus.ACTIVE);

		var afterJune = RecurrenceCalculator.computeSchedule(d("2026-05-15"), d("2026-06-30"), Frequency.MONTHLY,
				d("2026-06-15"));
		assertThat(afterJune.nextDueDate()).isNull();
		assertThat(afterJune.status()).isEqualTo(RecurringStatus.COMPLETED);
	}

	@Test
	void dueOccurrencesNeverIncludeFutureDatesOrDatesAfterTheEnd() {
		var due = RecurrenceCalculator.dueOccurrences(d("2026-04-15"), null, Frequency.MONTHLY, d("2026-04-15"),
				d("2026-06-15"));
		assertThat(due.dates()).containsExactly(d("2026-04-15"), d("2026-05-15"), d("2026-06-15"));
		assertThat(due.nextDueDate()).isEqualTo(d("2026-07-15"));

		var ended = RecurrenceCalculator.dueOccurrences(d("2026-04-15"), d("2026-05-20"), Frequency.MONTHLY,
				d("2026-04-15"), d("2026-06-15"));
		assertThat(ended.dates()).containsExactly(d("2026-04-15"), d("2026-05-15"));

		var notYet = RecurrenceCalculator.dueOccurrences(d("2026-07-01"), null, Frequency.MONTHLY, d("2026-07-01"),
				d("2026-06-15"));
		assertThat(notYet.dates()).isEmpty();
	}

	@Test
	void resumeSkipsMissedOccurrences() {
		var schedule = RecurrenceCalculator.resumeSchedule(d("2026-01-10"), null, Frequency.WEEKLY, d("2026-06-15"));
		assertThat(schedule.nextDueDate()).isEqualTo(d("2026-06-20"));
		assertThat(schedule.status()).isEqualTo(RecurringStatus.ACTIVE);
	}
}
