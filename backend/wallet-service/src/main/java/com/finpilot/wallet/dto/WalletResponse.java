package com.finpilot.wallet.dto;

import com.finpilot.wallet.entity.Wallet;

import java.time.Instant;
import java.util.UUID;

public record WalletResponse(UUID id, UUID userId, String currency, long balanceMinor, long version, Instant createdAt) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getUserId(), wallet.getCurrency(),
                wallet.getBalanceMinor(), wallet.getVersion(), wallet.getCreatedAt());
    }
}
