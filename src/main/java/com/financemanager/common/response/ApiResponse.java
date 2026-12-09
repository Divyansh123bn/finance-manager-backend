package com.financemanager.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/** Envelope for messages and errors; resource endpoints may return plain DTOs instead. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {

	public static <T> ApiResponse<T> success(String message, T data) {
		return new ApiResponse<>(true, message, data, Instant.now());
	}

	public static <T> ApiResponse<T> error(String message, T details) {
		return new ApiResponse<>(false, message, details, Instant.now());
	}
}
