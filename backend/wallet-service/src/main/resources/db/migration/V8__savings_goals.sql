CREATE TABLE savings_goals (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id),
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    name VARCHAR(80) NOT NULL,
    target_minor BIGINT NOT NULL,
    allocated_minor BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_savings_goals_name CHECK (length(trim(name)) BETWEEN 1 AND 80),
    CONSTRAINT ck_savings_goals_target CHECK (target_minor > 0),
    CONSTRAINT ck_savings_goals_allocated CHECK (allocated_minor >= 0 AND allocated_minor <= target_minor),
    CONSTRAINT ck_savings_goals_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_savings_goals_status CHECK (status IN ('ACTIVE','ARCHIVED'))
);
CREATE UNIQUE INDEX uq_savings_goals_owner_name ON savings_goals(owner_user_id,lower(name));
CREATE INDEX ix_savings_goals_wallet_active ON savings_goals(wallet_id) WHERE status='ACTIVE';

CREATE TABLE savings_goal_events (
    id UUID PRIMARY KEY,
    goal_id UUID NOT NULL REFERENCES savings_goals(id),
    event_type VARCHAR(16) NOT NULL,
    amount_minor BIGINT NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_savings_goal_events_type CHECK (event_type IN ('CONTRIBUTE','RELEASE')),
    CONSTRAINT ck_savings_goal_events_amount CHECK (amount_minor > 0),
    CONSTRAINT uq_savings_goal_events_idempotency UNIQUE(goal_id,event_type,idempotency_key)
);
