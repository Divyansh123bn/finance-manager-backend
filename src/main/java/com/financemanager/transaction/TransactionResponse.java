package com.financemanager.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record TransactionResponse(String id, String title, BigDecimal amount, TransactionType type,
		String categoryId, String accountId, LocalDate date, String description, TransactionStatus status, String sourceKey,
		Instant createdAt, Instant updatedAt) {

	public static TransactionResponse from(Transaction t) {
		return new TransactionResponse(t.getId(), t.getTitle(), t.getAmount(), t.getType(), t.getCategoryId(),
				t.getAccountId(), t.getDate(), t.getDescription(), t.getStatus(), t.getSourceKey(), t.getCreatedAt(), t.getUpdatedAt());
	}
}
