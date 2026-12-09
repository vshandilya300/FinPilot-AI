# FinPilot AI database schema

## Current migration state

`V1__create_wallet_schema.sql` is retained as originally applied. `V2__align_wallet_schema_with_roadmap.sql` migrates existing rows and aligns the schema with the Day 11 design. `V3__add_outbox_retry_state.sql` adds retry timing and error tracking to outbox rows. Amounts are stored as signed or unsigned integer minor units (`BIGINT`); application code must convert to and from decimal currency values at API boundaries. A legacy amount outside the `BIGINT` minor-unit range causes V2 to fail instead of silently truncating it.

The application user table is named `users`. `password_hash` is required so the next identity phase can add BCrypt authentication without another table rewrite. Existing pre-authentication rows receive the unusable sentinel `!`; it cannot authenticate and the application must replace it with a BCrypt hash before enabling login for that account. User status is constrained to `ACTIVE` or `DISABLED`.

Wallets currently enforce one wallet per user, a three-letter uppercase currency code, and a nonnegative balance. Transfers enforce a positive integer amount, distinct sender and recipient wallets, an allowed status, and a unique idempotency key per sender. Ledger deltas are signed: debits are negative and credits positive. A unique `(transfer_id, wallet_id)` prevents duplicate entries for one side of a transfer. Partial outbox indexes help locate unpublished events that are ready for retry.

## ER diagram

```mermaid
erDiagram
    USERS ||--o| WALLETS : owns
    WALLETS ||--o{ TRANSFERS : sends
    WALLETS ||--o{ TRANSFERS : receives
    TRANSFERS ||--o{ LEDGER_ENTRIES : records

    USERS {
        uuid id PK
        varchar email UK
        varchar full_name
        varchar password_hash
        varchar status
        timestamptz created_at
    }
    WALLETS {
        uuid id PK
        uuid user_id FK
        varchar currency
        bigint balance_minor
        bigint version
        timestamptz created_at
    }
    TRANSFERS {
        uuid id PK
        uuid sender_wallet_id FK
        uuid recipient_wallet_id FK
        bigint amount_minor
        varchar currency
        varchar status
        varchar idempotency_key
        timestamptz created_at
    }
    LEDGER_ENTRIES {
        uuid id PK
        uuid transfer_id FK
        uuid wallet_id FK
        bigint delta_minor
        timestamptz created_at
    }
    OUTBOX_EVENTS {
        uuid id PK
        uuid aggregate_id
        varchar event_type
        jsonb payload
        timestamptz published_at
        timestamptz created_at
        int attempt_count
        timestamptz next_attempt_at
        text last_error
    }
```

`wallets.user_id` has a unique constraint, so each user can own zero or one wallet in this MVP.

`outbox_events.aggregate_id` is intentionally polymorphic, so the outbox has no direct foreign key to one aggregate table. Add an aggregate index later if event consumer query patterns need one.

## Development seed data

Flyway always resolves the repeatable demo-user migration, but its default connection-local PostgreSQL setting is `off`, making it a no-op. The `dev` Spring profile sets that setting to `on` and inserts fixed demo users plus a disabled funding-reserve account. A dev-only seeder creates USD wallets for the `alex-transfer@example.test` and `sam-transfer@example.test` walkthrough accounts and funds each with $1,000 through normal idempotent transfers, including ledger and outbox records. Run wallet-service with `SPRING_PROFILES_ACTIVE=dev` to enable the fixtures. These accounts use `@example.test` addresses and are local fixtures only. Do not use the fixture credentials outside local development. The migration SQL stays identical across profiles, so switching profiles does not cause repeatable-migration checksum churn.

| Email | Development-only password |
| --- | --- |
| `alex@example.test` | `FinPilotLocalDemo1!` |
| `sam@example.test` | `FinPilotLocalDemo2!` |
| `alex-transfer@example.test` | `FinPilotLocalDemo1!` |
| `sam-transfer@example.test` | `FinPilotLocalDemo2!` |

## Accounting and integrity boundaries

For transfer amount `A` minor units, the wallet service persists ledger entries `-A` for the sender and `+A` for the recipient, the completed transfer, wallet balance changes, and a versioned outbox event in one PostgreSQL transaction. It locks both wallets in deterministic UUID order and validates source ownership, destination, matching currencies, and funds. The sender-scoped idempotency key replays a stored transfer when the destination and amount match, and rejects a different payload. The schema cannot enforce exactly two rows or that their deltas sum to zero by itself. The outbox publisher records retry state; reconciliation is still needed to compare wallet balances with the ledger. Redis caches only user-to-wallet ID mappings; all balance reads remain PostgreSQL-backed.
