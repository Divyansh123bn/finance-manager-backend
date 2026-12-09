package com.financemanager.goal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** currentAmount, remainingAmount and progressPercent are derived from the goal's entries. */
public record GoalResponse(String id, String name, String description, BigDecimal targetAmount, LocalDate targetDate,
		GoalCategory category, GoalPriority priority, GoalStatus status, String accountId, LocalDate completedDate,
		BigDecimal currentAmount, BigDecimal remainingAmount, BigDecimal progressPercent, Instant createdAt,
		Instant updatedAt) {
}
