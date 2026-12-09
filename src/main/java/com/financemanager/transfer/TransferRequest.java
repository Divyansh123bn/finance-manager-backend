package com.financemanager.transfer;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransferRequest(
		@NotBlank(message = "Select a source account") String fromAccountId,
		@NotBlank(message = "Select a destination account") String toAccountId,
		@NotNull(message = "Amount is required")
		@DecimalMin(value = "0", inclusive = false, message = "Amount must be greater than zero")
		@Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places") BigDecimal amount,
		@NotNull(message = "Date is required") LocalDate date,
		@Size(max = 200, message = "Description must be 200 characters or fewer") String description) {
}
