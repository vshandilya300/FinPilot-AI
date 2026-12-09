# FinPilot AI architecture

## Current implementation (through Day 21)

The Spring Boot identity-service runs on port 8080 and implements registration, BCrypt password hashing, and short-lived signed JWT access tokens. The wallet-service runs on port 8081, validates identity JWT signatures/issuer/expiry, and creates or reads the wallet belonging to the token subject. It also processes authenticated wallet-to-wallet transfers by locking both rows in UUID order and committing balance changes, a transfer record, two signed ledger entries, and an outbox event in one PostgreSQL transaction. A scheduled publisher sends committed events to Kafka with retry tracking. Redis caches only the user-to-wallet ID mapping; balances always load from PostgreSQL and Redis errors fall back to PostgreSQL. Both services expose OpenAPI documentation and RFC 9457 error responses. The current ERD and migration contract are in [database-schema.md](database-schema.md).

The React and TypeScript frontend has login and registration screens, a protected dashboard, a balance card, recent incoming and outgoing transfer history, and a confirmed transfer form with idempotent retries. The wallet service provides caller-scoped history and transfer endpoints; Vite proxies auth and wallet API requests to their respective backend services.

## Planned high-level services

- **API gateway:** future edge routing, request limits, and centralized external API policy.
- **Identity service:** registration, credentials, token issuance, and account lifecycle. A first implementation now exists; the current MVP shares the wallet database so its `users` foreign key remains intact.
- **Wallet service:** wallet ownership, currency, balances, and transfer orchestration. It owns the authoritative financial database and its migrations.
- **Ledger service or wallet-owned ledger module:** immutable debit and credit records, reconciliation, and audit queries. Keep ownership explicit before splitting into a separate deployable service.
- **Notification service:** delivery of transfer receipts from committed domain events.
- **AI service:** financial question answering and insights, with read-scoped access to authorized data and no direct write access to balances or ledger tables.
- **React/TypeScript frontend:** auth, wallet overview, and basic transfer initiation exist; analytics and assistant experiences remain planned.

These are future boundaries, not services that exist today. Begin with a modular application; split deployables only when operational or ownership needs justify it.

## PostgreSQL and ledger design

The migrated schema uses UUID primary keys, `BIGINT` minor-unit amounts, UTC-compatible `TIMESTAMPTZ` timestamps, foreign keys, and checks for positive transfer amounts, nonzero signed ledger deltas, nonnegative wallet balances, distinct transfer wallets, and valid currency and status values. A unique `(sender_wallet_id, idempotency_key)` makes retry identity sender-wallet scoped.

For a completed transfer of amount A, the wallet service writes a debit of A against the source wallet and a credit of A against the destination wallet, so the two signed entries sum to zero. The same database transaction persists both entries and updates wallet balances; deterministic pessimistic row locks serialize concurrent transfers and reduce deadlocks. A sender-scoped idempotency key returns the original transfer on an identical retry and rejects a different payload. PostgreSQL-backed concurrency tests cover overspend attempts and simultaneous retries. Reconciliation is still needed because row constraints alone cannot prove that ledger entries balance or that cached balances equal the ledger.

## Kafka events and delivery

Each completed transfer inserts a versioned outbox event in the same transaction as the transfer, ledger, and balances. The publisher claims ready rows with `FOR UPDATE SKIP LOCKED`, sends them using the transfer ID as the Kafka key, and marks them published after broker acknowledgement. Failures remain in PostgreSQL with an incremented attempt count, error summary, and capped exponential retry delay. A crash after broker acknowledgement but before the database commit can publish a duplicate, so consumers must deduplicate using `eventId`. Kafka events can feed notifications, analytics, and AI indexing; they do not replace authoritative transaction and ledger records. The notification consumer and inbox/deduplication table are Day 17 work.

## Redis cache boundary

The wallet service caches only the stable owner-to-wallet ID mapping for five minutes. It never caches balances or uses Redis to authorize a transfer. Cache misses, malformed values, and connection failures use PostgreSQL; the balance is read from PostgreSQL for every wallet response. This cache reduces a wallet-owner lookup while preserving PostgreSQL as the authority.

## Future AI and RAG pipeline

An ingestion pipeline can normalize permitted financial documents, redact sensitive values where possible, chunk text, generate embeddings, and store document metadata and vectors in PostgreSQL with pgvector. Retrieval must filter on the authenticated principal and document permissions before content reaches an LLM. Transaction-aware answers should use narrowly scoped, read-only tools over authorized records and explain provenance; model output is not a transaction command.

## Security boundaries

The identity layer authenticates the caller; the wallet application authorizes every financial action using the caller's identity and wallet ownership. The AI service receives only purpose-limited read data and has no credentials or tool that can initiate or approve transfers. Any future AI tool call that reaches a financial write path must be rejected unless independently authenticated, authorized, validated, and confirmed by the normal wallet service. Never put secrets in prompts, source control, or the frontend.
