# Wallet API and portfolio endpoints

Wallet-service listens on port 8081. All wallet operations require a valid `Authorization: Bearer <token>` from identity-service. It validates the HS256 signature using the shared `JWT_SECRET`, checks expiry and the configured `JWT_ISSUER`, and resolves the caller UUID from the signed `sub` claim. Wallet IDs and user IDs supplied by clients never select the owner.

OpenAPI JSON is available at `GET /v3/api-docs`; Swagger UI is at `/swagger-ui.html`. Controller errors use RFC 9457 problem details. Validation problems include an `errors` array with field and message entries.

## Create a wallet

`POST /api/wallet`

Request:

```json
{"currency":"USD"}
```

The currency must be a known ISO 4217 uppercase code. One wallet per user is enforced by both service checks and a database unique constraint. New wallets always start at `balanceMinor: 0`; no fake funds are added.

## Read the authenticated user's wallet

`GET /api/wallet`

There is no user ID parameter. The response contains the wallet selected by the verified token subject. A user with no wallet receives 404.

## Transfer between wallets

`POST /api/transfers` moves minor units from the caller's wallet to the destination wallet. The source wallet is always resolved from the verified token subject. The request cannot choose a source wallet or user.

Required `Idempotency-Key` header (1–255 characters) and JSON body:

```http
POST /api/transfers
Authorization: Bearer <token>
Idempotency-Key: transfer-2026-001
Content-Type: application/json
```

```json
{"destinationWalletId":"<wallet-uuid>","amountMinor":250}
```

The service locks both wallet rows in UUID order, checks source ownership, destination, matching currencies, available funds, and self-transfer, then updates both balances and writes one completed transfer, two signed ledger entries, and one outbox event in one PostgreSQL transaction. The entries are `-amountMinor` for the sender and `+amountMinor` for the recipient. A failure rolls back the balance, transfer, ledger, and outbox changes together. Retrying with the same key and identical destination/amount returns the original transfer without writing again. Reusing the key with a different destination or amount returns `409`.

The outbox publisher sends committed `transfer.completed.v1` events to Kafka asynchronously. The event includes a stable `eventId`, schema version, transfer ID, wallet IDs, amount in minor units, currency, and event time. Kafka delivery is at least once; consumers should deduplicate by `eventId`. Publisher failures are persisted and retried with exponential delays starting at 5 seconds and capped at 15 minutes.

## Recent transfer history

`GET /api/transfers` returns up to the latest 20 transfers where the authenticated user's wallet is either the sender or recipient. Each entry includes `direction` (`OUTGOING` or `INCOMING`), amount in minor units, currency, status, timestamp, and the other wallet's ID. The wallet ID is derived from the verified token subject; clients cannot request another wallet's history.

## Status codes

- `201`: wallet created or transfer completed.
- `200`: the caller's wallet or recent transfer history returned.
- `400`: malformed request or unsupported currency.
- `409`: authenticated user already has a wallet, conflicting idempotency-key reuse, currency mismatch, or insufficient funds.
- `401`: missing, invalid, expired, or incorrectly issued token.
- `404`: no source wallet exists for the authenticated user, or destination wallet does not exist.

There is no funding endpoint. Wallet balances start at zero and only change through completed transfers.

Redis stores only the authenticated user-to-wallet ID mapping for up to five minutes. The wallet response always reads the balance from PostgreSQL. Redis cache misses and connection failures use PostgreSQL directly.

## Portfolio analytics and transaction explorer

All `/api/v1` endpoints below require the same bearer token. They resolve the wallet from the token subject and never accept a wallet ID from the caller. Analytics and category totals include completed transfers only, retain one wallet currency per response, and derive balance history from signed ledger entries.

- `GET /api/v1/analytics/summary?from=<ISO-8601>&to=<ISO-8601>` returns sent, received, net flow, transfer count, and categorized expense totals. The maximum range is 366 days.
- `GET /api/v1/analytics/cashflow?from=<ISO-8601>&to=<ISO-8601>&bucket=day|week|month` returns ledger-derived opening-to-period balances and inflow/outflow series.
- `GET /api/v1/transactions?limit=20&cursor=<opaque>&sort=NEWEST` returns keyset-paginated history. Optional filters include `status`, `direction`, `from`, `to`, `minAmount`, `maxAmount`, and `search`. Page size is capped at 100.
- `GET /api/v1/transactions/{id}` returns a wallet-scoped receipt view and signed ledger impact. `POST /api/v1/transactions/{id}/reversal` requires an `Idempotency-Key`; it writes a new opposite transfer and links it to the original without editing ledger history. The reverse transfer must still satisfy balance and currency rules.
- `GET /api/v1/transactions/export` applies the transaction filters and returns CSV, capped at 5,000 rows with spreadsheet-formula-safe text fields.

## Categories, budgets, insights, and notifications

- `GET /api/v1/categories?month=YYYY-MM` returns expense categories with current/prior month totals; `POST /api/v1/categories` adds an owner-scoped category. `PUT /api/v1/transactions/{id}/category/{categoryId}` maps one category to a transaction for the authenticated wallet, and `DELETE /api/v1/transactions/{id}/category` clears it. P2P transfers are not automatically classified as household expenses.
- `GET /api/v1/budgets?month=YYYY-MM`, `PUT /api/v1/budgets`, and `GET /api/v1/insights?month=YYYY-MM` expose monthly limits and deterministic rule-based insights. Amounts use decimal major units at the API boundary and `NUMERIC(19,2)` storage; transfers and ledger continue using integer minor units.
- `GET/PUT /api/v1/notification-preferences` manages opt-in and amount threshold settings. `GET /api/v1/notifications` lists the caller's inbox; `POST /api/v1/notifications/read` marks it read. The Kafka consumer deduplicates by event ID in `notification_inbox`, retries failures, then routes poison messages to the topic's `.DLT`.

The new additive Flyway migration is `V4__portfolio_analytics_and_events.sql`; V1–V3 remain unchanged. Existing balances remain authoritative in PostgreSQL, and Redis is not used for money calculations.
