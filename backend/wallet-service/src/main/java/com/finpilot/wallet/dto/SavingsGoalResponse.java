package com.finpilot.wallet.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SavingsGoalResponse(UUID id, String name, long targetMinor, long allocatedMinor,
                                  long availableMinor, String currency, String status, Instant createdAt,
                                  LocalDate targetDate) {
}
