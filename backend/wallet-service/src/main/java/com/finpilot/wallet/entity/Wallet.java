package com.finpilot.wallet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallets")
public class Wallet {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "balance_minor", nullable = false)
    private long balanceMinor;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Wallet() {
    }

    public Wallet(UUID id, UUID userId, String currency, long balanceMinor, long version, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.currency = currency;
        this.balanceMinor = balanceMinor;
        this.version = version;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getCurrency() {
        return currency;
    }

    public long getBalanceMinor() {
        return balanceMinor;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void debit(long amountMinor) {
        if (amountMinor <= 0 || balanceMinor < amountMinor) {
            throw new IllegalArgumentException("Debit must be positive and within the available balance");
        }
        balanceMinor -= amountMinor;
    }

    public void credit(long amountMinor) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("Credit must be positive");
        }
        balanceMinor = Math.addExact(balanceMinor, amountMinor);
    }
}
