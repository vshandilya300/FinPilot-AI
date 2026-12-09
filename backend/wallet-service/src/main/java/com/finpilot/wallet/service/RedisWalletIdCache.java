package com.finpilot.wallet.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(name = "app.cache.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisWalletIdCache implements WalletIdCache {

    private static final Logger log = LoggerFactory.getLogger(RedisWalletIdCache.class);
    private static final String KEY_PREFIX = "finpilot:wallet-owner:v1:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisWalletIdCache(StringRedisTemplate redis,
                              @Value("${app.cache.redis.ttl:5m}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    @Override
    public Optional<UUID> getWalletId(UUID userId, Supplier<Optional<UUID>> databaseLookup) {
        String key = KEY_PREFIX + userId;
        try {
            String value = redis.opsForValue().get(key);
            if (value != null) {
                try {
                    return Optional.of(UUID.fromString(value));
                } catch (IllegalArgumentException malformedValue) {
                    redis.delete(key);
                    log.warn("Discarded malformed wallet ID cache entry for user {}", userId);
                }
            }
        } catch (DataAccessException exception) {
            log.debug("Wallet ID cache unavailable; reading PostgreSQL", exception);
        }

        Optional<UUID> walletId = databaseLookup.get();
        walletId.ifPresent(id -> {
            try {
                redis.opsForValue().set(key, id.toString(), ttl);
            } catch (DataAccessException exception) {
                log.debug("Could not populate wallet ID cache; PostgreSQL result is still valid", exception);
            }
        });
        return walletId;
    }

    @Override
    public void evict(UUID userId) {
        try {
            redis.delete(KEY_PREFIX + userId);
        } catch (DataAccessException exception) {
            log.debug("Could not evict wallet ID cache entry for user {}", userId, exception);
        }
    }
}
