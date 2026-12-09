package com.finpilot.wallet.events;

import java.time.Instant;
import java.util.UUID;

public record TransferCompletedEvent(
        int schemaVersion,
        UUID eventId,
        String eventType,
        Instant occurredAt,
        UUID transferId,
        UUID senderWalletId,
        UUID recipientWalletId,
        long amountMinor,
        String currency) {

    public static final String TYPE = "transfer.completed.v1";
}
