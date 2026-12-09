package com.financemanager.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
		@NotBlank(message = "Name is required") @Size(max = 100, message = "Name must be 100 characters or fewer") String name,
		@NotBlank(message = "Email is required") @Email(message = "Email must be valid") @Size(max = 254) String email,
		@NotBlank(message = "Password is required")
		@Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters") String password) {
}
