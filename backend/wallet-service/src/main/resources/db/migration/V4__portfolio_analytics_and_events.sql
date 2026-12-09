ALTER TABLE transfers ADD COLUMN correlation_id UUID;

CREATE TABLE categories (
    id UUID PRIMARY KEY,
    owner_user_id UUID REFERENCES users(id),
    name VARCHAR(80) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    color VARCHAR(7) NOT NULL DEFAULT '#6B8F71',
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    is_archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_categories_kind CHECK (kind IN ('EXPENSE', 'INCOME', 'TRANSFER')),
    CONSTRAINT ck_categories_color CHECK (color ~ '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT ck_categories_scope CHECK (is_system = (owner_user_id IS NULL))
);
CREATE UNIQUE INDEX uq_categories_user_name
    ON categories(owner_user_id, lower(name)) WHERE owner_user_id IS NOT NULL;

INSERT INTO categories (id, name, kind, color, is_system) VALUES
    ('30000000-0000-4000-8000-000000000001', 'Housing', 'EXPENSE', '#678F79', TRUE),
    ('30000000-0000-4000-8000-000000000002', 'Groceries', 'EXPENSE', '#9AAE62', TRUE),
    ('30000000-0000-4000-8000-000000000003', 'Transport', 'EXPENSE', '#6F91A6', TRUE),
    ('30000000-0000-4000-8000-000000000004', 'Utilities', 'EXPENSE', '#C59B5F', TRUE),
    ('30000000-0000-4000-8000-000000000005', 'Health', 'EXPENSE', '#BF7D74', TRUE),
    ('30000000-0000-4000-8000-000000000006', 'Shopping', 'EXPENSE', '#9B84A8', TRUE),
    ('30000000-0000-4000-8000-000000000007', 'Other', 'EXPENSE', '#79857F', TRUE),
    ('30000000-0000-4000-8000-000000000008', 'Transfer', 'TRANSFER', '#788B9B', TRUE);

CREATE TABLE transfer_categories (
    transfer_id UUID NOT NULL REFERENCES transfers(id),
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    category_id UUID NOT NULL REFERENCES categories(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (transfer_id, wallet_id)
);
CREATE INDEX ix_transfer_categories_wallet_category ON transfer_categories(wallet_id, category_id);

CREATE TABLE budgets (
    id UUID PRIMARY KEY,
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    category_id UUID NOT NULL REFERENCES categories(id),
    month_start DATE NOT NULL,
    amount_limit NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_budgets_amount_positive CHECK (amount_limit > 0),
    CONSTRAINT ck_budgets_month_start CHECK (EXTRACT(DAY FROM month_start) = 1),
    CONSTRAINT ck_budgets_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT uq_budgets_wallet_category_month UNIQUE (wallet_id, category_id, month_start)
);

CREATE TABLE notification_preferences (
    user_id UUID PRIMARY KEY REFERENCES users(id),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    transfer_threshold NUMERIC(19, 2),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_notification_threshold CHECK (transfer_threshold IS NULL OR transfer_threshold > 0)
);

CREATE TABLE notification_inbox (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES notification_inbox(event_id),
    user_id UUID NOT NULL REFERENCES users(id),
    transfer_id UUID NOT NULL REFERENCES transfers(id),
    title VARCHAR(120) NOT NULL,
    message VARCHAR(240) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMPTZ,
    CONSTRAINT uq_notifications_event_user UNIQUE (event_id, user_id)
);
CREATE INDEX ix_notifications_user_created ON notifications(user_id, created_at DESC, id DESC);

CREATE TABLE transfer_reversals (
    original_transfer_id UUID PRIMARY KEY REFERENCES transfers(id),
    reversal_transfer_id UUID NOT NULL UNIQUE REFERENCES transfers(id),
    initiated_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_transfer_reversal_distinct CHECK (original_transfer_id <> reversal_transfer_id)
);

-- EXPLAIN ANALYZE on the current four-row demo database uses a sequential scan.
-- These composite indexes support the wallet-scoped keyset query as history grows.
CREATE INDEX ix_transfers_sender_created_id
    ON transfers(sender_wallet_id, created_at DESC, id DESC);
CREATE INDEX ix_transfers_recipient_created_id
    ON transfers(recipient_wallet_id, created_at DESC, id DESC);
