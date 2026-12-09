package com.finpilot.wallet.events;

import java.time.Instant;
import java.util.UUID;

public record PaymentOperationEvent(int schemaVersion, UUID eventId, String eventType, Instant occurredAt,
                                    UUID operationId, UUID walletId, String kind, String status,
                                    long amountMinor, String currency) {
    public static final String COMPLETED = "payment.completed.v1";
    public static final String FAILED = "payment.failed.v1";
}
