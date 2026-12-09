package com.financemanager.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record TransferResponse(String id, String fromAccountId, String toAccountId, BigDecimal amount, LocalDate date,
		String description, Instant createdAt, Instant updatedAt) {

	public static TransferResponse from(Transfer t) {
		return new TransferResponse(t.getId(), t.getFromAccountId(), t.getToAccountId(), t.getAmount(), t.getDate(),
				t.getDescription(), t.getCreatedAt(), t.getUpdatedAt());
	}
}
