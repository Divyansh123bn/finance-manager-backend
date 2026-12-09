package com.financemanager.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** month is required for MONTHLY budgets and ignored for YEARLY ones; the date range is derived from period, month and year. */
public record BudgetRequest(
		@NotBlank(message = "Budget name is required")
		@Size(max = 60, message = "Name must be 60 characters or fewer") String name,
		@NotBlank(message = "Select a category") String categoryId,
		@NotNull(message = "Budget amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Budget amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal amount,
		@NotNull(message = "Select a budget period") BudgetPeriod period,
		@Min(value = 1, message = "Month must be between 1 and 12")
		@Max(value = 12, message = "Month must be between 1 and 12") Integer month,
		@NotNull(message = "Select a valid year")
		@Min(value = 2000, message = "Select a valid year") @Max(value = 2100, message = "Select a valid year") Integer year,
		@Min(value = 1, message = "Alert threshold must be between 1 and 100")
		@Max(value = 100, message = "Alert threshold must be between 1 and 100") Integer alertThreshold) {
}
