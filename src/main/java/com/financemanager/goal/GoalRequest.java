package com.financemanager.goal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** currentAmount is the starting saved amount and is only used when creating; afterwards use contributions. */
public record GoalRequest(
		@NotBlank(message = "Goal name is required")
		@Size(max = 60, message = "Name must be 60 characters or fewer") String name,
		@Size(max = 250, message = "Description must be 250 characters or fewer") String description,
		@NotNull(message = "Target amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Target amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal targetAmount,
		@DecimalMin(value = "0", message = "Enter 0 or a positive amount")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal currentAmount,
		@NotNull(message = "Target date is required") LocalDate targetDate,
		@NotNull(message = "Select a category") GoalCategory category,
		@NotNull(message = "Select a priority") GoalPriority priority,
		String accountId) {
}
