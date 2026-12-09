CREATE TABLE payment_operations (
    id UUID PRIMARY KEY,
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    kind VARCHAR(16) NOT NULL,
    amount_minor BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(24) NOT NULL,
    provider_reference VARCHAR(100) NOT NULL UNIQUE,
    idempotency_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_payment_operations_kind CHECK (kind IN ('FUNDING', 'WITHDRAWAL')),
    CONSTRAINT ck_payment_operations_amount CHECK (amount_minor > 0),
    CONSTRAINT ck_payment_operations_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_payment_operations_status CHECK (status IN
        ('PENDING', 'POSTED', 'FAILED', 'REQUESTED', 'HELD', 'PROCESSING', 'SETTLED', 'PENDING_REVIEW')),
    CONSTRAINT uq_payment_operations_idempotency UNIQUE (wallet_id, kind, idempotency_key)
);
CREATE INDEX ix_payment_operations_wallet_created
    ON payment_operations(wallet_id, created_at DESC, id DESC);
CREATE INDEX ix_payment_operations_stuck
    ON payment_operations(status, updated_at)
    WHERE status IN ('PENDING', 'REQUESTED', 'HELD', 'PROCESSING', 'PENDING_REVIEW');

CREATE TABLE payment_journal_entries (
    id UUID PRIMARY KEY,
    operation_id UUID NOT NULL REFERENCES payment_operations(id),
    account_type VARCHAR(24) NOT NULL,
    wallet_id UUID REFERENCES wallets(id),
    delta_minor BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_payment_journal_account CHECK (account_type IN ('WALLET', 'SIMULATED_CLEARING')),
    CONSTRAINT ck_payment_journal_wallet CHECK
        ((account_type = 'WALLET' AND wallet_id IS NOT NULL) OR
         (account_type = 'SIMULATED_CLEARING' AND wallet_id IS NULL)),
    CONSTRAINT ck_payment_journal_nonzero CHECK (delta_minor <> 0),
    CONSTRAINT uq_payment_journal_operation_account UNIQUE (operation_id, account_type)
);
CREATE INDEX ix_payment_journal_wallet_created
    ON payment_journal_entries(wallet_id, created_at DESC) WHERE wallet_id IS NOT NULL;
