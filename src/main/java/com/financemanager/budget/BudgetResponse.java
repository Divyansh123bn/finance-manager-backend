package com.financemanager.budget;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Budget fields plus figures calculated from the user's expense transactions (never stored). */
public record BudgetResponse(String id, String name, String categoryId, BigDecimal amount, BudgetPeriod period,
		Integer month, Integer year, LocalDate startDate, LocalDate endDate, int alertThreshold,
		BigDecimal spent, BigDecimal remaining, BigDecimal overspent, BigDecimal utilizationPercent,
		BudgetStatus status, Instant createdAt, Instant updatedAt) {
}
