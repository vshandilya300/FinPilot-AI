package com.finpilot.identity.dto;

import java.util.UUID;

public record UserResponse(UUID id, String email, String fullName) {
}
