ALTER TABLE payment_operations DROP CONSTRAINT ck_payment_operations_status;
ALTER TABLE payment_operations ADD CONSTRAINT ck_payment_operations_status CHECK (status IN
    ('PENDING', 'POSTED', 'FAILED', 'REQUESTED', 'HELD', 'PROCESSING', 'SETTLED', 'PENDING_REVIEW', 'CANCELLED'));

CREATE TABLE wallet_holds (
    id UUID PRIMARY KEY,
    operation_id UUID NOT NULL UNIQUE REFERENCES payment_operations(id),
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    amount_minor BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_wallet_holds_amount CHECK (amount_minor > 0),
    CONSTRAINT ck_wallet_holds_status CHECK (status IN ('ACTIVE', 'RELEASED', 'SETTLED'))
);
CREATE INDEX ix_wallet_holds_active_wallet ON wallet_holds(wallet_id) WHERE status='ACTIVE';
