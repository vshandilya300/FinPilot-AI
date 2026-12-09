package com.finpilot.wallet.dto;

import com.finpilot.wallet.entity.Transfer;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID id, UUID senderWalletId, UUID recipientWalletId, long amountMinor,
                               String currency, String status, Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getSenderWalletId(), transfer.getRecipientWalletId(),
                transfer.getAmountMinor(), transfer.getCurrency(), transfer.getStatus(), transfer.getCreatedAt());
    }
}
