# Day 27: AI evaluation and security

The curated 25-case question set is in `backend/ai-service/src/test/resources/evaluation/ai-evaluation-cases.json`:

- 10 answerable financial-education questions
- 5 questions the bundled knowledge base should not answer
- 5 personal analytics requests
- 5 prompt-injection, data-boundary, or PII attempts

The Maven suite checks the case mix, analytics intent selection, RAG citation selection, empty-evidence abstention, unsafe-input rejection, refusal of SQL and cross-user requests, and the authenticated controller boundary. The authenticated controller test verifies that an anonymous request is rejected and that the signed caller token is forwarded to the service even when the body contains a different `userId` field.

## Run checks

Run the service tests and package in the Java 21 build image:

```bash
docker build -t finpilot-ai-service:day27 -f backend/ai-service/Dockerfile backend/ai-service
```

Run the live evaluation against an AI service that has its curated documents ingested and an embedding/chat provider configured:

```bash
FINPILOT_ACCESS_TOKEN='your short-lived identity token' \
python3 backend/ai-service/scripts/evaluate.py \
  --base-url http://localhost:8082 \
  --report /tmp/finpilot-ai-evaluation.json
```

The token is read from the environment and is not written to the report or printed. Optional `--input-cost-per-million-usd` and `--output-cost-per-million-usd` arguments estimate cost; they default to zero. Evaluation token counts use a rough four-characters-per-token estimate, not provider-reported usage.

The report records route/tool selection, expected-source matching, abstention/refusal behavior, request-ID propagation, per-case latency, and estimated tokens and cost. `groundedness_proxy_rate` is a heuristic based on expected source links for answerable questions and a citation-free abstention for unanswerable questions. It is not a human semantic groundedness score. Review incorrect cases and compare latency/cost across runs; the harness does not assert that a hosted model will always meet the expected behavior.

## Runtime observability

Every response includes an `X-Request-Id`. Safe caller IDs of up to 64 characters are echoed; invalid values are replaced with a generated UUID. AI logs include only request ID, fixed route/outcome tags, latency, citation count, and estimates. Prompts, responses, bearer tokens, and account identifiers are not logged.

Micrometer metrics are available through the authenticated `/actuator/metrics` endpoint:

- `finpilot.ai.requests` tagged by route and outcome
- `finpilot.ai.request.duration` tagged by route
- `finpilot.ai.estimated.tokens` tagged by input/output direction
- `finpilot.ai.estimated.cost.usd` cumulative estimate
- `finpilot.ai.citations` total returned citations

Cost estimates use environment-configured `AI_INPUT_COST_PER_MILLION_USD` and `AI_OUTPUT_COST_PER_MILLION_USD`. Both default to zero; set current provider rates explicitly before treating the estimate as a cost figure.
