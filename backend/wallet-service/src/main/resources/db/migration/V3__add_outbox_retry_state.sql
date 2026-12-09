ALTER TABLE outbox_events
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN last_error TEXT;

CREATE INDEX ix_outbox_events_ready
    ON outbox_events (next_attempt_at, created_at, id)
    WHERE published_at IS NULL;
