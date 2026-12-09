package com.finpilot.wallet.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(name = "app.cache.redis.enabled", havingValue = "false")
public class NoOpWalletIdCache implements WalletIdCache {

    @Override
    public Optional<UUID> getWalletId(UUID userId, Supplier<Optional<UUID>> databaseLookup) {
        return databaseLookup.get();
    }

    @Override
    public void evict(UUID userId) {
    }
}
