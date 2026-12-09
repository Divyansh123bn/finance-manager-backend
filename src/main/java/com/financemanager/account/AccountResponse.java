package com.financemanager.account;

import java.math.BigDecimal;
import java.time.Instant;

/** balance is derived (see AccountBalanceService) and never stored; clients may ignore it on write. */
public record AccountResponse(String id, String name, AccountType type, BigDecimal openingBalance, String currency,
		String description, boolean isActive, BigDecimal balance, Instant createdAt, Instant updatedAt) {

	public static AccountResponse from(Account a, BigDecimal balance) {
		return new AccountResponse(a.getId(), a.getName(), a.getType(), a.getOpeningBalance(), a.getCurrency(),
				a.getDescription(), a.isActive(), balance, a.getCreatedAt(), a.getUpdatedAt());
	}
}
