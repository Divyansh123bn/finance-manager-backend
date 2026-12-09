package com.financemanager.transaction;

import java.time.LocalDate;

public record TransactionFilter(TransactionType type, String accountId, String categoryId, LocalDate dateFrom,
		LocalDate dateTo) {
}
