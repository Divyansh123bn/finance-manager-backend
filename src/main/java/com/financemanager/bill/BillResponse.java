package com.financemanager.bill;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record BillResponse(String id, String name, BigDecimal amount, String categoryId, String accountId,
		LocalDate dueDate, LocalDate startDate, BillFrequency frequency, String notes, BillPaymentState status,
		LocalDate paidDate, BillDisplayStatus displayStatus, Instant createdAt, Instant updatedAt) {

	public static BillResponse from(Bill b, BillDisplayStatus displayStatus) {
		return new BillResponse(b.getId(), b.getName(), b.getAmount(), b.getCategoryId(), b.getAccountId(),
				b.getDueDate(), b.getStartDate(), b.getFrequency(), b.getNotes(), b.getStatus(), b.getPaidDate(),
				displayStatus, b.getCreatedAt(), b.getUpdatedAt());
	}
}
