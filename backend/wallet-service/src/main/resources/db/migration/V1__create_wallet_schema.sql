CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL UNIQUE,
    full_name VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE wallets (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users (id),
    currency VARCHAR(3) NOT NULL,
    balance NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_wallets_balance_nonnegative CHECK (balance >= 0),
    CONSTRAINT ck_wallets_currency_length CHECK (char_length(currency) = 3)
);
CREATE INDEX ix_wallets_user_id ON wallets (user_id);

CREATE TABLE transfers (
    id UUID PRIMARY KEY,
    source_wallet_id UUID NOT NULL REFERENCES wallets (id),
    destination_wallet_id UUID NOT NULL REFERENCES wallets (id),
    amount NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(24) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_transfers_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transfers_distinct_wallets CHECK (source_wallet_id <> destination_wallet_id),
    CONSTRAINT ck_transfers_currency_length CHECK (char_length(currency) = 3),
    CONSTRAINT uq_transfers_source_idempotency UNIQUE (source_wallet_id, idempotency_key)
);
CREATE INDEX ix_transfers_destination_wallet_id ON transfers (destination_wallet_id);
CREATE INDEX ix_transfers_created_at ON transfers (created_at);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    transfer_id UUID NOT NULL REFERENCES transfers (id),
    wallet_id UUID NOT NULL REFERENCES wallets (id),
    amount NUMERIC(19, 2) NOT NULL,
    entry_type VARCHAR(6) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_ledger_entries_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT'))
);
CREATE INDEX ix_ledger_entries_transfer_id ON ledger_entries (transfer_id);
CREATE INDEX ix_ledger_entries_wallet_created_at ON ledger_entries (wallet_id, created_at);
