package com.finpilot.wallet.dto;

import com.finpilot.wallet.entity.Transfer;

import java.time.Instant;
import java.util.UUID;

public record TransferHistoryResponse(UUID id, UUID counterpartyWalletId, String direction,
                                      long amountMinor, String currency, String status, Instant createdAt) {

    public static TransferHistoryResponse from(Transfer transfer, UUID walletId) {
        boolean outgoing = walletId.equals(transfer.getSenderWalletId());
        UUID counterpartyWalletId = outgoing ? transfer.getRecipientWalletId() : transfer.getSenderWalletId();
        return new TransferHistoryResponse(transfer.getId(), counterpartyWalletId,
                outgoing ? "OUTGOING" : "INCOMING", transfer.getAmountMinor(), transfer.getCurrency(),
                transfer.getStatus(), transfer.getCreatedAt());
    }
}
