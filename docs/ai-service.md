# AI service foundation

The AI service is a stateless Spring Boot 4.1 service on port `8082`, using Spring AI 2.0.3. It accepts one user message per request and does not persist chat history. It runs alongside the existing Spring Boot 3.5 services.

## Chat API

`POST /api/ai/chat` requires a bearer token issued by the identity service. The service validates the shared HS256 signing secret and issuer. The request body has no account identifier. For supported account questions, the service forwards the verified caller's bearer token to protected read-only wallet analytics endpoints.

Request:

```json
{
  "message": "What is the difference between a debit card and a credit card?"
}
```

Successful response:

```json
{
  "answer": "...",
  "disclaimer": "Informational only; not financial, investment, tax, or legal advice.",
  "citations": [],
  "route": "RAG"
}
```

The message must contain 1 to 2,000 characters. Email addresses and long card or account-number-like values are rejected before the prompt reaches the provider. Empty provider configuration returns `503`; provider failures return a generic `502` response without exposing provider details.

## Provider configuration

The provider defaults to `disabled`, so local app startup does not require an API key and makes no external model requests. To enable OpenAI, put these values in the local `.env` file:

```dotenv
AI_PROVIDER=openai
OPENAI_BASE_URL=https://api.openai.com
OPENAI_API_KEY=your-provider-key
OPENAI_CHAT_MODEL=gpt-4o-mini
```

`OPENAI_API_KEY` is read from the environment and must not be committed. `OPENAI_BASE_URL` can point to an OpenAI-compatible endpoint. When enabled, the message is sent to that configured model provider; this service does not persist it. Model output is capped at 400 tokens by default (`AI_MAX_TOKENS` can change the limit).

## Safety boundary

Prompt injection and requests to initiate transfers are refused. The model cannot issue SQL or mutate wallet data. Requests for personal data are routed by deterministic Java rules to one of three wallet service endpoints: monthly categorized spend, category breakdown, or the latest five transactions. The wallet service verifies the forwarded JWT and scopes each query to its subject. The AI receives only minimal aggregates or a redacted transaction list; counterparty labels and transaction IDs are omitted. Monthly spend includes completed outgoing transfers assigned an EXPENSE category, so uncategorized transfers and withdrawals are excluded. Only the current or previous month is supported for month-based questions. Other personal-data questions are refused.

Personal analytics require the wallet service at `WALLET_SERVICE_URL` (`http://localhost:8081` for local runs; Compose sets the internal service URL). The AI explains trusted results but does not calculate them. Model configuration is required for natural-language responses.

General financial education uses the curated RAG corpus and responds with structured citations. See [rag-ingestion.md](rag-ingestion.md) for indexing and retrieval configuration.

The authenticated React chat page is available at `/copilot`. It shows source citations as external links, offers example questions for both knowledge and account summaries, and keeps the active conversation in page memory only. It displays the informational disclaimer and reminds users not to include credentials or full account numbers.

The API also returns a fixed `route` tag (`RAG`, an analytics tool name, `REFUSAL`, or `ABSTAINED`) and an `X-Request-Id` response header. These support the Day 27 evaluation harness and request-level observability. See [ai-evaluation.md](ai-evaluation.md) for the test set, evaluator, and metrics.
# Local Ollama setup

The `ollama` provider runs chat and embeddings locally. It does not require `OPENAI_API_KEY`; the OpenAI starter stays inactive when `AI_PROVIDER=ollama`. The default models are `qwen2.5:1.5b` for chat and `nomic-embed-text` for retrieval. The local embedding model emits 768 dimensions; the application zero pads vectors to the existing `vector(1536)` column, so no applied migration is changed.

On this Fedora development image, the normal installer cannot create a system service because the execution environment blocks `sudo` (`no new privileges`). Ollama can instead be installed in the user directory from the official Linux archive. Then run:

```bash
./scripts/ollama-dev.sh start
~/.local/bin/ollama pull qwen2.5:1.5b
~/.local/bin/ollama pull nomic-embed-text
cp .env.ollama.example .env.ollama
docker compose --env-file .env --env-file .env.ollama --profile app up -d --build
```

The AI container uses Docker's host-gateway mapping. `scripts/ollama-dev.sh` keeps Ollama itself bound to `127.0.0.1:11434` and opens a small TCP bridge only on Docker's `host-gateway` address; it does not bind to LAN interfaces or publish a Compose port. It also limits Ollama to one loaded model and one parallel generation for low-memory machines. Stop the local processes with `./scripts/ollama-dev.sh stop`; stop Compose containers without removing data with `docker compose --env-file .env --env-file .env.ollama --profile app down`.

The default chat context is 2,048 tokens and output is capped at 256 tokens. On an approximately 8 GB machine, model inference may use swap and respond slowly, especially while the rest of the Docker stack is active. The Copilot's existing loading indicator remains visible while a request runs; service failures and timeouts return a friendly retry message.

Personal account questions route to authenticated read-only wallet endpoints. Balance, categorized spending, categories, recent transactions, and budget limits/usage are calculated or returned by the wallet service as `BigDecimal` values; the LLM only explains those facts. The AI service has no transfer, deposit, withdrawal, update, or SQL tools.

