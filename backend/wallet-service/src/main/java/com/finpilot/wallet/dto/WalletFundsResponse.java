package com.finpilot.wallet.dto;

import java.util.UUID;

public record WalletFundsResponse(UUID walletId, String currency, long postedBalanceMinor,
                                  long reservedMinor, long availableMinor) {
}
