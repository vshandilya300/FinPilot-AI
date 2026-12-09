-- V1 is already applied in existing databases. This migration preserves its
-- rows while moving amounts to integer minor units and adding Day 11 structures.

ALTER TABLE app_users RENAME TO users;
ALTER TABLE users
    ADD COLUMN password_hash VARCHAR(100) NOT NULL DEFAULT '!';
ALTER TABLE users
    ALTER COLUMN password_hash DROP DEFAULT,
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    ADD CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED'));

ALTER TABLE wallets RENAME COLUMN balance TO balance_minor;
ALTER TABLE wallets
    ALTER COLUMN balance_minor TYPE BIGINT
    USING (balance_minor * 100)::BIGINT;
ALTER TABLE wallets
    ADD CONSTRAINT uq_wallets_user_id UNIQUE (user_id);
ALTER TABLE wallets DROP CONSTRAINT ck_wallets_currency_length;
UPDATE wallets SET currency = upper(currency);
ALTER TABLE wallets
    ADD CONSTRAINT ck_wallets_currency_format CHECK (currency ~ '^[A-Z]{3}$');

ALTER TABLE transfers RENAME COLUMN source_wallet_id TO sender_wallet_id;
ALTER TABLE transfers RENAME COLUMN destination_wallet_id TO recipient_wallet_id;
ALTER TABLE transfers RENAME COLUMN amount TO amount_minor;
ALTER TABLE transfers
    ALTER COLUMN amount_minor TYPE BIGINT
    USING (amount_minor * 100)::BIGINT;
ALTER TABLE transfers DROP CONSTRAINT ck_transfers_currency_length;
UPDATE transfers SET currency = upper(currency);
ALTER TABLE transfers
    ADD CONSTRAINT ck_transfers_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_transfers_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'));
ALTER INDEX ix_transfers_destination_wallet_id RENAME TO ix_transfers_recipient_wallet_id;

ALTER TABLE ledger_entries DROP CONSTRAINT ck_ledger_entries_amount_positive;
ALTER TABLE ledger_entries DROP CONSTRAINT ck_ledger_entries_type;
ALTER TABLE ledger_entries RENAME COLUMN amount TO delta_minor;
ALTER TABLE ledger_entries
    ALTER COLUMN delta_minor TYPE BIGINT
    USING ((delta_minor * 100)::BIGINT * CASE entry_type WHEN 'DEBIT' THEN -1 ELSE 1 END);
ALTER TABLE ledger_entries DROP COLUMN entry_type;
ALTER TABLE ledger_entries
    ADD CONSTRAINT ck_ledger_entries_delta_nonzero CHECK (delta_minor <> 0),
    ADD CONSTRAINT uq_ledger_entries_transfer_wallet UNIQUE (transfer_id, wallet_id);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_outbox_events_unpublished
    ON outbox_events (created_at, id)
    WHERE published_at IS NULL;
