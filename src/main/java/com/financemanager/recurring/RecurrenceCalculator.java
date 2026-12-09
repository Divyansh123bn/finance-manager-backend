package com.financemanager.recurring;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Schedule arithmetic. The n-th occurrence is always computed from the start date (not from the previous
 * occurrence), so a monthly schedule starting on the 31st gives Jan 31, Feb 28, Mar 31 instead of drifting.
 */
public final class RecurrenceCalculator {

	private static final int MAX_STEPS = 20000;
	private static final int MAX_CATCH_UP = 366;

	public record Schedule(LocalDate nextDueDate, RecurringStatus status) {
	}

	public record DueOccurrences(List<LocalDate> dates, LocalDate nextDueDate) {
	}

	private RecurrenceCalculator() {
	}

	public static LocalDate occurrenceDate(LocalDate start, Frequency frequency, int index) {
		return switch (frequency) {
			case DAILY -> start.plusDays(index);
			case WEEKLY -> start.plusWeeks(index);
			case MONTHLY -> start.plusMonths(index);
			case QUARTERLY -> start.plusMonths(3L * index);
			case YEARLY -> start.plusYears(index);
		};
	}

	/** First occurrence on or after the given date, or null if none is found within a sane horizon. */
	public static LocalDate firstOccurrenceOnOrAfter(LocalDate start, Frequency frequency, LocalDate date) {
		for (int i = 0; i < MAX_STEPS; i++) {
			LocalDate candidate = occurrenceDate(start, frequency, i);
			if (!candidate.isBefore(date)) {
				return candidate;
			}
		}
		return null;
	}

	public static LocalDate firstOccurrenceAfter(LocalDate start, Frequency frequency, LocalDate date) {
		return firstOccurrenceOnOrAfter(start, frequency, date.plusDays(1));
	}

	/** Next due date and status given the last occurrence already generated; COMPLETED once past the end date. */
	public static Schedule computeSchedule(LocalDate start, LocalDate end, Frequency frequency, LocalDate lastGenerated) {
		LocalDate next = lastGenerated == null ? start : firstOccurrenceAfter(start, frequency, lastGenerated);
		return scheduleFor(next, end);
	}

	/** Resuming skips what was missed while paused and continues from the next occurrence on/after today. */
	public static Schedule resumeSchedule(LocalDate start, LocalDate end, Frequency frequency, LocalDate today) {
		return scheduleFor(firstOccurrenceOnOrAfter(start, frequency, today), end);
	}

	/** Occurrences that are due (on or before today, not after the end date); never future ones. */
	public static DueOccurrences dueOccurrences(LocalDate start, LocalDate end, Frequency frequency,
			LocalDate nextDueDate, LocalDate today) {
		List<LocalDate> dates = new ArrayList<>();
		LocalDate next = nextDueDate;
		while (next != null && !next.isAfter(today) && (end == null || !next.isAfter(end))
				&& dates.size() < MAX_CATCH_UP) {
			dates.add(next);
			next = firstOccurrenceAfter(start, frequency, next);
		}
		return new DueOccurrences(dates, next);
	}

	private static Schedule scheduleFor(LocalDate next, LocalDate end) {
		if (next == null || (end != null && next.isAfter(end))) {
			return new Schedule(null, RecurringStatus.COMPLETED);
		}
		return new Schedule(next, RecurringStatus.ACTIVE);
	}
}
