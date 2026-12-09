package com.financemanager.bill;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BillRequest(
		@NotBlank(message = "Bill name is required")
		@Size(max = 80, message = "Name must be 80 characters or fewer") String name,
		@NotNull(message = "Amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal amount,
		@NotBlank(message = "Select a category") String categoryId,
		@NotBlank(message = "Select an account") String accountId,
		@NotNull(message = "Due date is required") LocalDate dueDate,
		@NotNull(message = "Select a frequency") BillFrequency frequency,
		@Size(max = 250, message = "Notes must be 250 characters or fewer") String notes) {
}
