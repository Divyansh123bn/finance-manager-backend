package com.financemanager.recurring;

import com.financemanager.transaction.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecurringRequest(
		@NotNull(message = "Type is required") TransactionType type,
		@NotBlank(message = "Title is required")
		@Size(max = 100, message = "Title must be 100 characters or fewer") String title,
		@Size(max = 250, message = "Description must be 250 characters or fewer") String description,
		@NotNull(message = "Amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal amount,
		@NotBlank(message = "Select a category") String categoryId,
		@NotBlank(message = "Select an account") String accountId,
		@NotNull(message = "Select a frequency") Frequency frequency,
		@NotNull(message = "Start date is required") LocalDate startDate,
		LocalDate endDate) {
}
