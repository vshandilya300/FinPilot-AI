package com.finpilot.wallet.service;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisWalletIdCacheTest {

    @Test
    void returnsCachedWalletIdWithoutSkippingBalanceDatabaseReadAtServiceBoundary() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("finpilot:wallet-owner:v1:" + userId)).thenReturn(walletId.toString());
        RedisWalletIdCache cache = new RedisWalletIdCache(redis, Duration.ofMinutes(5));

        Optional<UUID> result = cache.getWalletId(userId, () -> Optional.empty());

        assertThat(result).contains(walletId);
        verify(values, never()).set(anyString(), anyString(), eq(Duration.ofMinutes(5)));
    }

    @Test
    void fallsBackToPostgresAndReturnsItsResultWhenRedisIsUnavailable() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        UUID walletId = UUID.randomUUID();
        when(redis.opsForValue()).thenThrow(new DataAccessResourceFailureException("Redis unavailable"));
        RedisWalletIdCache cache = new RedisWalletIdCache(redis, Duration.ofMinutes(5));

        Optional<UUID> result = cache.getWalletId(UUID.randomUUID(), () -> Optional.of(walletId));

        assertThat(result).contains(walletId);
    }
}
