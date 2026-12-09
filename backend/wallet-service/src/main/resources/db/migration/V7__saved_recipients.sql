CREATE TABLE saved_recipients (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id),
    recipient_wallet_id UUID NOT NULL REFERENCES wallets(id),
    alias VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    archived_at TIMESTAMPTZ,
    CONSTRAINT ck_saved_recipients_alias CHECK (length(trim(alias)) BETWEEN 1 AND 80),
    CONSTRAINT uq_saved_recipients_owner_wallet UNIQUE(owner_user_id, recipient_wallet_id)
);
CREATE INDEX ix_saved_recipients_owner_created ON saved_recipients(owner_user_id, created_at DESC)
    WHERE archived_at IS NULL;
