package com.financemanager.user;

public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
}
