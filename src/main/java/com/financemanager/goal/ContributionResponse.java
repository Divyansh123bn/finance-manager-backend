package com.financemanager.goal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ContributionResponse(String id, String goalId, BigDecimal amount, ContributionType type, LocalDate date,
		String accountId, String notes, String requestId, Instant createdAt, Instant updatedAt) {

	public static ContributionResponse from(GoalContribution c) {
		return new ContributionResponse(c.getId(), c.getGoalId(), c.getAmount(), c.getType(), c.getDate(),
				c.getAccountId(), c.getNotes(), c.getRequestId(), c.getCreatedAt(), c.getUpdatedAt());
	}
}
