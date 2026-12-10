# FinPilot AI

FinPilot AI is a full-stack wallet and personal finance demo. It combines a responsive dashboard with secure identity and wallet services, an auditable transfer ledger, analytics, budgets, savings goals, and simulated wallet funding and withdrawals.

> **Demo only:** FinPilot does not connect to banks or payment networks. All balances and money movements are simulated.

## Features

- Email registration and login with short-lived JWT access tokens.
- User-scoped wallets and wallet-to-wallet transfers with idempotency protection.
- Double-entry ledger records and a transactional outbox for transfer events.
- Responsive Overview, Analytics, Transactions, Wallet, Budgets, and Goals sections.
- Cashflow, balance history, spending categories, and monthly budget comparisons.
- Searchable, filterable, cursor-paginated transaction history with receipts and CSV export.
- Simulated funding and withdrawals, including pending operation status and withdrawal holds.
- Savings goals with target dates and fund allocations reserved from the available wallet balance.
- PostgreSQL migrations, Redis wallet-ID caching, Kafka event delivery, and reconciliation checks.

## Technology

| Area | Stack |
| --- | --- |
| Frontend | React, TypeScript, Vite, Tailwind CSS, React Router |
| Identity and wallet services | Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA |
| Data and messaging | PostgreSQL 16, Flyway, Redis 8, Apache Kafka 4.4 |
| Local development | Docker Compose, Maven Wrapper, npm |

## Run the complete app

### Requirements

- Docker Engine and the Docker Compose plugin
- Git
- OpenSSL (optional, to generate local secrets)

### Start

1. Copy `.env.example` to `.env`.
2. Set `POSTGRES_PASSWORD` and `REDIS_PASSWORD` to local-only values. Set `JWT_SECRET` to a random secret of at least 32 bytes; for example, generate one with `openssl rand -hex 32`.
3. From the repository root, build and start the application:

   ```bash
   docker compose --profile app up -d --build
   ```

4. Open [http://localhost:5173](http://localhost:5173). Check service health with:

   ```bash
   docker compose ps
   ```

Compose binds published ports to `127.0.0.1`. The app profile starts PostgreSQL, Redis, Kafka, the identity, wallet, and AI services, and the frontend. To start only the infrastructure services, omit `--profile app`.

Stop the containers with `docker compose --profile app down`. The command keeps the database volumes. Do not commit `.env`; it is ignored by Git.

To build the full stack and run a clean smoke test with temporary credentials, ports, containers, and data volumes, run `./scripts/docker-smoke-test.sh`. It verifies container health, frontend proxy routing, registration/login, and wallet creation/read, then removes its isolated Compose project and volumes.

## Run services separately

To run the frontend through Vite, start PostgreSQL, Redis, and Kafka with Docker Compose, then run the wallet service and identity service with Java 21. Each backend service includes a Maven Wrapper.

```bash
./backend/wallet-service/mvnw spring-boot:run
./backend/identity-service/mvnw spring-boot:run
./backend/ai-service/mvnw spring-boot:run
```

In another terminal:

```bash
cd frontend
npm ci
npm run dev
```

Vite serves the app at `http://localhost:5173` and proxies identity requests to port `8080` and wallet requests to port `8081`. Leave `VITE_API_BASE_URL` empty to use this proxy.

## Services and API

| Service | Default port | Main endpoints |
| --- | ---: | --- |
| Frontend | 5173 | React application |
| Identity service | 8080 | `POST /api/auth/register`, `POST /api/auth/login` |
| Wallet service | 8081 | `/api/wallet`, `/api/transfers`, `/api/v1/*` |
| AI service | 8082 | `POST /api/ai/chat` |

Wallet and AI endpoints require a valid bearer token. The wallet owner is derived from the token subject. OpenAPI documentation is available from the identity and wallet services at `/v3/api-docs`; Swagger UI is available at `/swagger-ui.html`.

The wallet API includes transaction history and export, analytics, spending categories, budgets, insights, notifications, saved recipients, savings goals, simulated funding and withdrawals, and wallet funds. See [docs/wallet-api.md](docs/wallet-api.md) and [docs/identity-auth.md](docs/identity-auth.md) for endpoint details.

The AI Copilot is available at `/copilot` after sign-in. It sends questions to the AI service with the same bearer token issued by the identity service; conversations are held only in page memory and are not persisted. The default local provider is Ollama (`qwen2.5:1.5b`) and requires no cloud API key. For Docker Compose, Ollama remains on the Fedora host and the AI service reaches it through `host.docker.internal`; the Compose port is not published. Local RAG embeddings use `nomic-embed-text`, while vectors are padded to the existing pgvector width without changing applied migrations. The Copilot displays RAG source links and supports read-only categorized-spend summaries, category breakdowns, and recent transfers. The model receives only aggregate totals or a short redacted transaction list and cannot issue SQL or initiate payments.

Keep the existing `.env` private and unchanged if desired. Copy `.env.ollama.example` to `.env.ollama`, then start with `docker compose --env-file .env --env-file .env.ollama --profile app up -d --build`. The optional overlay selects Ollama, blanks the unused OpenAI key for the AI container, and enables one-time knowledge indexing. See `docs/ai-service.md` for local model, network, and stop commands.

See [docs/ai-service.md](docs/ai-service.md) for request format, provider configuration, and safety boundaries.

For the RAG knowledge corpus, pgvector migration, and opt-in document ingestion, see [docs/rag-ingestion.md](docs/rag-ingestion.md).

For the 25-case AI evaluation set, security checks, live evaluation harness, and request metrics, see [docs/ai-evaluation.md](docs/ai-evaluation.md).

## Architecture and data

The identity service registers users and issues HS256 JWTs. The wallet service validates tokens and owns wallet operations. PostgreSQL is the source of truth for wallet balances, transfers, ledger entries, payment operations, budgets, and savings goals. Flyway manages schema changes; applied migrations are immutable.

Transfers lock wallets in a stable order and write both wallet balance changes, a completed transfer, balanced ledger entries, and an outbox event in one database transaction. A publisher sends committed events to Kafka with retry support. Redis stores only user-to-wallet ID mappings; it never stores authoritative balances. Periodic reconciliation checks ledger and wallet projections.

See [docs/architecture.md](docs/architecture.md), [docs/database-schema.md](docs/database-schema.md), and [docs/upgrade-audit.md](docs/upgrade-audit.md) for the detailed design and operational notes.

## Configuration

The root `.env.example` lists the environment variables used by Docker Compose. Required local secrets include:

| Variable | Purpose |
| --- | --- |
| `POSTGRES_PASSWORD` | Password for the local PostgreSQL service |
| `REDIS_PASSWORD` | Password for the local Redis service |
| `JWT_SECRET` | HS256 signing key used by identity and wallet services |

Compose publishes PostgreSQL on `5432`, Redis on `6380`, Kafka on `9092`, identity on `8080`, wallet on `8081`, and the frontend on `5173` by default. Change the corresponding `*_PORT` setting in `.env` if a port is already in use.

## Development checks

Use Java 21 for the backend commands. The wallet integration tests use Docker to run PostgreSQL test containers.

```bash
./backend/identity-service/mvnw test
./backend/wallet-service/mvnw test
```

Run frontend checks from `frontend/`:

```bash
npm run lint
npm run build
```

GitHub Actions runs frontend lint/build and both Java test suites on pushes and pull requests.

## Security and limitations

- Access tokens are stored in browser `sessionStorage` and cleared on sign-out or when the tab closes.
- Protected APIs derive account ownership from the validated JWT; clients cannot select another user's wallet.
- Passwords are stored as BCrypt hashes. Secrets belong in `.env`, never in source control.
- Funding and withdrawals use a simulated provider. Transfers only move demo balances between FinPilot wallets.
- This Compose setup is for local development. It is not a production deployment or a payment service.
