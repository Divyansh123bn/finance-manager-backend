package com.financemanager.transaction;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** Serialized lowercase ("completed", "pending", "failed") to match the frontend model. */
public enum TransactionStatus {
	COMPLETED, PENDING, FAILED;

	@JsonValue
	public String toJson() {
		return name().toLowerCase(Locale.ROOT);
	}

	@JsonCreator
	public static TransactionStatus fromJson(String value) {
		return valueOf(value.trim().toUpperCase(Locale.ROOT));
	}
}
