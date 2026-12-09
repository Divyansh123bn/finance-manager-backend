package com.financemanager.category;

import com.financemanager.transaction.TransactionType;

import java.time.Instant;

public record CategoryResponse(String id, String name, TransactionType type, String color, Instant createdAt,
		Instant updatedAt) {

	public static CategoryResponse from(Category c) {
		return new CategoryResponse(c.getId(), c.getName(), c.getType(), c.getColor(), c.getCreatedAt(),
				c.getUpdatedAt());
	}
}
