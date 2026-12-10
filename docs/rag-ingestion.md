# Day 23: RAG knowledge ingestion

The AI service ships with 12 short, original financial-literacy guides under `backend/ai-service/src/main/resources/knowledge/`. Each Markdown file has a title and a source URL in its front matter. The content is a concise paraphrase of the linked public source, not a copy of the source page. The starter set includes CFPB, SEC Investor.gov, and Reserve Bank of India material.

## Storage and chunking

Flyway migration `V1__create_knowledge_base.sql` enables pgvector and creates `knowledge_documents` and `knowledge_chunks`. It uses its own `ai_flyway_schema_history` table so the wallet service's Flyway versions remain independent. The schema stores each source URL and a SHA-256 content hash; chunks carry the parent ID, ordinal, source metadata, text, and a 1,536-dimensional embedding. A cosine HNSW index supports the next roadmap stage's similarity lookup.

The ingestion pipeline uses Spring AI `TokenTextSplitter` with a 520-token base window and adds an approximate 70-word overlap between adjacent chunks (about 60-100 tokens for typical English text). It uses OpenAI's `text-embedding-3-small` by default. Embeddings are generated before the database replacement transaction; unchanged source hashes are skipped, while changed documents replace their prior chunks atomically.

## Run ingestion

The schema migration runs when the AI service starts. Import is opt-in and does not run while `AI_PROVIDER=disabled`:

```dotenv
AI_PROVIDER=openai
OPENAI_API_KEY=your-provider-key
RAG_INGEST_ON_STARTUP=true
```

Then start the AI service and its PostgreSQL dependency:

```bash
docker compose --profile app up -d --build ai-service
```

On each opted-in startup, the curated source set is checked and only documents whose content hash changed are re-embedded. The API does not accept arbitrary document uploads. The chat path embeds each question, selects the nearest four chunks by pgvector cosine distance, then discards results below `RAG_MINIMUM_SIMILARITY` (default `0.28`). The answer prompt receives only those passages as untrusted evidence and must cite them as `[S1]`, `[S2]`, and so on. The response includes structured citations containing the document title, source URL, chunk ID, and chunk index. If no passage meets the threshold, or the model returns no valid evidence reference, the service abstains without returning an uncited answer. Tune the threshold against a representative question set before relying on it for evaluation.

Questions and documents are sent to the configured embedding provider; questions and retrieved passages are also sent to the configured chat provider. Keep provider credentials in `.env`, and review each source and its intended use before adding it to the bundled corpus.
