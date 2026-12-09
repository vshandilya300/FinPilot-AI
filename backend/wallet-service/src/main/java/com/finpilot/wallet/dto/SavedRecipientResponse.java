package com.finpilot.wallet.dto;

import java.time.Instant;
import java.util.UUID;

public record SavedRecipientResponse(UUID id, UUID recipientWalletId, String alias, Instant createdAt) {
}
