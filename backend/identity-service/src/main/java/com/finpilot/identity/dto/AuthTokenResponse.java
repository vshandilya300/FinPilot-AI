package com.finpilot.identity.dto;

public record AuthTokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}
