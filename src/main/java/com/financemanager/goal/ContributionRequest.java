package com.financemanager.goal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ContributionRequest(
		@NotNull(message = "Type is required") ContributionType type,
		@NotNull(message = "Amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal amount,
		@NotNull(message = "Date is required") LocalDate date,
		String accountId,
		@Size(max = 200, message = "Notes must be 200 characters or fewer") String notes,
		@Size(max = 100, message = "Request id must be 100 characters or fewer") String requestId) {
}
