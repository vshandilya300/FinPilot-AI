# FinPilot non-AI upgrade audit

Audit date: 2026-12-10
Scope: Chunk 0 of the non-AI upgrade roadmap. No application behavior or database schema was changed during this audit.

## Existing project map

| Area | Current implementation |
| --- | --- |
| Identity | `backend/identity-service` is a Java 21 / Spring Boot service for registration and login. It issues JWTs using the shared PostgreSQL `users` table. |
| Wallet API | `backend/wallet-service` owns wallet creation and reads, authenticated transfers, portfolio APIs, Flyway migrations, Kafka publication/consumption, and Redis wallet lookup caching. |
| Frontend | `frontend` is a Vite, React, and TypeScript app with registration/login, protected dashboard, wallet creation, transfer review/send, analytics, category budgets, deterministic insights, transaction detail, cursor history, search/status filtering, and CSV export. |
| Runtime | `docker-compose.yml` defines PostgreSQL 16, Redis, Kafka, and optional app containers. The running local stack currently has PostgreSQL, Redis, and Kafka healthy. Wallet service responds on port 8081. |
| Tests | Identity has controller, auth-service, and JWT tests. Wallet has controller, service, Redis cache, outbox publisher, JWT configuration, and PostgreSQL/Testcontainers transfer concurrency tests. |

## Routes and access control

- Identity: `POST /api/auth/register`, `POST /api/auth/login`.
- Wallet: authenticated `GET/POST /api/wallet`, transfer creation and recent history under `/api/transfers`.
- Portfolio: authenticated wallet-scoped analytics summary/cashflow, transaction list/detail/reversal/export, categories and transaction categorization, budgets, insights, notification preferences, and notifications under `/api/v1`.
- Wallet security is stateless JWT resource-server authentication. Wallet ownership is resolved from the authenticated token subject, rather than a client-supplied owner ID. Status and health routes are public.

## Data and accounting baseline

- The local database reports successful Flyway versions V1 through V4: create wallet schema, align schema with the roadmap, add outbox retry state, and add portfolio analytics/events. Repeatable demo-user entries also exist in Flyway history.
- Existing local row counts at audit time: 7 users, 7 wallets, 6 transfers, 12 ledger entries. These are observations only; this audit did not mutate database records.
- V1 stored decimal wallet balances; V2 converted balances and transfer amounts to integer minor units (`BIGINT`) and renamed the user/wallet/transfer columns. V3 added outbox retry fields and transfer correlation IDs. V4 added categories, budgets, notifications, reversals, and history indexes.
- Wallet `balance_minor` is the authoritative available balance projection. Completed wallet-to-wallet transfers update both wallet rows, insert a transfer and two signed ledger deltas (`-amount` and `+amount`), and insert the outbox event in the same PostgreSQL transaction. For internal transfers, the deltas sum to zero. This is not a general journal with explicit clearing and wallet liability accounts.
- Transfer idempotency is scoped to sender wallet plus `Idempotency-Key`; the service compares destination and amount on replay. Wallet rows are locked in UUID order before balance checks and updates. Amounts are integer minor units.
- Funding and withdrawal APIs and payment-operation/hold state do not exist. Existing local demo funding is represented as ordinary transfers from a seeded reserve wallet when the dev profile is used; this is not an end-user simulated-payment workflow.

## Kafka and Redis baseline

- A transfer completion outbox row is inserted with the transfer. The scheduled publisher claims ready rows, waits for Kafka send acknowledgement, marks success, and records capped exponential retry delay and error text on failure. There is no terminal dead-letter state or retry ceiling in the current implementation.
- The notification consumer inserts an event ID into `notification_inbox` and writes notifications transactionally. A duplicate inbox event is ignored, giving this consumer a database-backed deduplication point. The tested outbox currently publishes transfer completion only.
- Redis holds only user-to-wallet-ID mappings with a TTL. PostgreSQL is queried on cache misses or Redis errors; wallet balances are not cached. Wallet creation evicts the relevant mapping.
- No recurring reconciliation job was found for wallet projection drift, missing/unbalanced ledger effects, or stuck payment operations.

## Analytics and interface baseline

- Analytics summary and cashflow are computed server-side from completed transfers and signed ledger entries, scoped to the authenticated wallet. Pending and failed transfers are excluded. The React dashboard renders a cashflow bar chart and the current 30-day summary from API data.
- The current API does not expose the roadmap's separate balance-history or transaction-volume series, nor do I see time-range controls in the dashboard.
- Transaction detail already shows a printable receipt view, status, timestamp, counterparty label, and ledger impact. It is a browser print view rather than a downloadable receipt branded `SIMULATED / NOT A BANK RECEIPT`.
- Search, status filtering, keyset pagination, and CSV export are present. Saved recipients and savings goals/pockets are not present. Categories and monthly budgets are already represented in V4 and the portfolio APIs.

## Baseline verification

| Check | Result |
| --- | --- |
| `frontend: npm run build` | Passed (TypeScript and Vite production build). |
| `backend/identity-service: ./mvnw test` with system Java | Blocked before tests: system Java does not support compiler release 21. |
| `backend/identity-service: ./mvnw test` with the documented JDK 21 | Failed: 10 tests run, 1 failure. `JwtServiceTest.rejectsTokenWithInvalidSignature` expected an exception but received none. This is a pre-existing baseline issue and is not changed in Chunk 0. |
| `backend/wallet-service: ./mvnw test` with system Java | Blocked before tests: system Java does not support compiler release 21. |
| `backend/wallet-service: ./mvnw test` with the documented JDK 21 | Passed: 28 tests, 0 failures/errors/skips, including the Testcontainers PostgreSQL concurrency suite. |
| `docker compose ps --all` | PostgreSQL, Redis, and Kafka report healthy. App containers are not part of the currently running Compose profile. |
| `GET http://localhost:8081/api/v1/status` | HTTP 200, wallet service reports RUNNING. |
| `GET http://localhost:8081/actuator/health` | HTTP 200, status UP. |

Use the JDK 21 path documented in `README.md` for backend commands. No database backup was taken because this read-only audit did not perform a risky change.

## Prioritized implementation plan for Chunks 1–6

Migrations below are proposals for the relevant approved chunk only. Keep V1–V4 unchanged, write additive forward-only migrations, and preserve all existing rows.

1. **Chunk 1 – simulated funding:** Add a funding operation record with wallet, kind, amount, currency, status, provider reference, idempotency key, and timestamps. Keep provider outcomes behind a server-side simulation workflow. Link posted effects to the existing transfer/signed-ledger model only after explicitly defining how a simulated clearing wallet participates; do not let a browser assert success.
2. **Chunk 2 – simulated withdrawal:** Add wallet holds with a unique operation relationship and lifecycle timestamps/status. Lock the wallet and hold rows when calculating availability; settle or release a hold once, only after a trusted simulated result.
3. **Chunk 3 – analytics:** Reuse wallet-scoped database aggregation and ledger history. Add balance-history and volume endpoints, selectable time windows, and chart components; reconcile results against completed ledger deltas and exclude pending/failed events and internal transfers from income.
4. **Chunk 4 – transaction experience:** Preserve current search, status filter, keyset pagination, and CSV behavior. Add owned saved-recipient records and a downloadable demo receipt using the existing transaction detail data.
5. **Chunk 5 – money management:** Reuse V4 categories and budgets. Add ownership-scoped savings-goal records and explicit ledger-backed allocation/withdrawal effects; do not count funding as income or let goals increase total wallet funds.
6. **Chunk 6 – reliability:** Extend outbox coverage to funding/withdrawal terminal outcomes with stable event IDs. Bound and expose consumer retry/dead-letter behavior, retain idempotent consumer writes, and add reconciliation for transfer/payment effects, ledger totals, wallet projection drift, and stuck operations. Keep Redis limited to disposable lookup/read data and invalidate it on relevant changes.

Before each chunk changes files, review that chunk's concrete file list and migration impact. Keep authentication, ownership checks, financial invariants, and relevant tests active throughout. Chunk 7 is explicitly outside this audit and remains postponed.

## Git/worktree condition

The repository began on an unborn `main` branch with a large staged project snapshot, numerous staged-to-working-tree modifications, and additional untracked files. Those existing changes were left untouched. A feature branch, `codex/chunk-0-audit`, was created for the roadmap work; the audit document is the only new deliverable for this chunk.
