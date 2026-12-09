package com.financemanager.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Same shape and option values as the frontend settings object (settingsModel.js). */
public record SettingsData(
		@NotNull(message = "Profile is required") @Valid Profile profile,
		@NotNull(message = "Appearance is required") @Valid Appearance appearance,
		@NotNull(message = "Regional settings are required") @Valid Regional regional,
		@NotNull(message = "Notifications are required") @Valid Notifications notifications,
		@NotNull(message = "Preferences are required") @Valid Preferences preferences) {

	public record Profile(
			@Size(max = 80, message = "Name must be 80 characters or fewer") String fullName,
			@Size(max = 120, message = "Email must be 120 characters or fewer") String email,
			@Size(max = 30, message = "Phone must be 30 characters or fewer") String phone,
			@Size(max = 500, message = "Image URL must be 500 characters or fewer") String avatarUrl) {
	}

	public record Appearance(
			@NotNull(message = "Select a theme")
			@Pattern(regexp = "light|dark|system", message = "Unsupported theme") String theme) {
	}

	public record Regional(
			@NotNull(message = "Select a currency")
			@Pattern(regexp = "INR|USD|EUR|GBP|JPY|AED", message = "Unsupported currency") String currency,
			@NotNull(message = "Select a date format")
			@Pattern(regexp = "DD/MM/YYYY|MM/DD/YYYY|YYYY-MM-DD", message = "Unsupported date format") String dateFormat,
			@Min(value = 0, message = "Week must start on Sunday (0) or Monday (1)")
			@Max(value = 1, message = "Week must start on Sunday (0) or Monday (1)") int weekStartsOn) {
	}

	public record Notifications(
			@NotNull Boolean billReminders,
			@NotNull Boolean overdueBills,
			@NotNull Boolean budgetWarnings,
			@NotNull Boolean goalReminders,
			@NotNull Boolean recurringReminders) {
	}

	public record Preferences(
			@NotNull(message = "Select a dashboard range")
			@Pattern(regexp = "CURRENT_MONTH|PREVIOUS_MONTH", message = "Unsupported dashboard range") String dashboardRange,
			@NotNull(message = "Select a transaction sort")
			@Pattern(regexp = "newest|oldest|highest|lowest", message = "Unsupported transaction sort") String transactionSort,
			@NotNull(message = "Select a landing page")
			@Pattern(regexp = "/|/transactions|/accounts|/budgets|/recurring|/bills|/reports|/goals",
					message = "Unsupported landing page") String landingPage,
			@NotNull(message = "Select a density")
			@Pattern(regexp = "comfortable|compact", message = "Unsupported density") String density) {
	}

	public static SettingsData defaults(String fullName, String email) {
		return new SettingsData(
				new Profile(fullName, email, "", ""),
				new Appearance("system"),
				new Regional("INR", "DD/MM/YYYY", 1),
				new Notifications(true, true, true, true, true),
				new Preferences("CURRENT_MONTH", "newest", "/", "comfortable"));
	}
}
