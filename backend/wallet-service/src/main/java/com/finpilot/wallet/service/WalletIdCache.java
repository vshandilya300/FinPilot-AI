package com.finpilot.wallet.service;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface WalletIdCache {

    Optional<UUID> getWalletId(UUID userId, Supplier<Optional<UUID>> databaseLookup);

    void evict(UUID userId);
}
