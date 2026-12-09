package com.finpilot.wallet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "wallet_id", nullable = false)
    private UUID walletId;

    @Column(name = "delta_minor", nullable = false)
    private long deltaMinor;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    public LedgerEntry(UUID id, UUID transferId, UUID walletId, long deltaMinor, Instant createdAt) {
        this.id = id;
        this.transferId = transferId;
        this.walletId = walletId;
        this.deltaMinor = deltaMinor;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTransferId() {
        return transferId;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public long getDeltaMinor() {
        return deltaMinor;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
