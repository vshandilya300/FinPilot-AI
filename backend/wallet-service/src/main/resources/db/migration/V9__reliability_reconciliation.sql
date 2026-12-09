ALTER TABLE outbox_events ADD COLUMN dead_lettered_at TIMESTAMPTZ;
CREATE INDEX ix_outbox_events_dead_lettered ON outbox_events(dead_lettered_at) WHERE dead_lettered_at IS NOT NULL;

-- Preserve the current projection as a baseline so reconciliation can detect
-- drift without changing historical wallet balances or ledger rows.
ALTER TABLE wallets ADD COLUMN opening_balance_minor BIGINT;
UPDATE wallets w SET opening_balance_minor = w.balance_minor
    - COALESCE((SELECT SUM(le.delta_minor) FROM ledger_entries le WHERE le.wallet_id=w.id),0)
    - COALESCE((SELECT SUM(pe.delta_minor) FROM payment_journal_entries pe WHERE pe.wallet_id=w.id AND pe.account_type='WALLET'),0);
ALTER TABLE wallets ALTER COLUMN opening_balance_minor SET DEFAULT 0;
ALTER TABLE wallets ALTER COLUMN opening_balance_minor SET NOT NULL;

CREATE TABLE payment_operation_event_inbox (
    event_id UUID PRIMARY KEY,
    operation_id UUID NOT NULL REFERENCES payment_operations(id),
    event_type VARCHAR(100) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_payment_event_inbox_operation ON payment_operation_event_inbox(operation_id,received_at);
