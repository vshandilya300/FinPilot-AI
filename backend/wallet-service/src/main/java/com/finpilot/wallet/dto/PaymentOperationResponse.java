package com.finpilot.wallet.dto;

import java.time.Instant;
import java.util.UUID;

public record PaymentOperationResponse(UUID id, String kind, long amountMinor, String currency,
                                       String status, Instant createdAt, Instant updatedAt, String providerReference) {
}
