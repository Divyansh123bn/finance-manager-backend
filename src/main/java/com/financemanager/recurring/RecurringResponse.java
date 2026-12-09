package com.financemanager.recurring;

import com.financemanager.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record RecurringResponse(String id, String title, String description, BigDecimal amount, TransactionType type,
		String categoryId, String accountId, Frequency frequency, LocalDate startDate, LocalDate endDate,
		LocalDate nextDueDate, LocalDate lastGeneratedDate, RecurringStatus status, Instant createdAt,
		Instant updatedAt) {

	public static RecurringResponse from(Recurring r) {
		return new RecurringResponse(r.getId(), r.getTitle(), r.getDescription(), r.getAmount(), r.getType(),
				r.getCategoryId(), r.getAccountId(), r.getFrequency(), r.getStartDate(), r.getEndDate(),
				r.getNextDueDate(), r.getLastGeneratedDate(), r.getStatus(), r.getCreatedAt(), r.getUpdatedAt());
	}
}
