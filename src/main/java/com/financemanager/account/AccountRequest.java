package com.financemanager.account;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AccountRequest(
		@NotBlank(message = "Account name is required")
		@Size(max = 50, message = "Name must be 50 characters or fewer") String name,
		@NotNull(message = "Account type is required") AccountType type,
		@NotNull(message = "Opening balance is required")
		@DecimalMin(value = "0", message = "Opening balance cannot be negative")
		@Digits(integer = 15, fraction = 2, message = "Opening balance must have at most 2 decimal places") BigDecimal openingBalance,
		@Pattern(regexp = "INR", message = "Unsupported currency") String currency,
		@Size(max = 200, message = "Description must be 200 characters or fewer") String description,
		Boolean isActive) {
}
