package com.financemanager.category;

import com.financemanager.transaction.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
		@NotBlank(message = "Category name is required")
		@Size(max = 50, message = "Name must be 50 characters or fewer") String name,
		@NotNull(message = "Category type is required") TransactionType type,
		@Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Color must be a hex value like #16a34a") String color) {
}
