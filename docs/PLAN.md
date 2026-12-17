# Implementation plan

Each stage ends with something you can run, plus tests. A stage starts only when the one before it is done.

| Stage | Delivers | Status |
|---|---|---|
| 0 | Project setup | done |
| 1 | Unified API and provider adapters | done |
| 2 | Retries and fallback | done |
| 3 | API keys and request log | done |
| 4 | Rate limits | done |
| 5 | Exact cache | done |
| 6 | Semantic cache | |
| 7 | Smart routing | |
| 8 | Dashboard | |

## Request flow once everything is in place

```
POST /v1/chat
  -> authenticate API key            (3)
  -> rate limit                      (4)
  -> exact cache, semantic cache     (5, 6)  hit: log it and return
  -> choose a model                  (7)
  -> call provider, retry, fall back (1, 2)
  -> fill the caches                 (5, 6)
  -> log the request                 (3)     shown on the dashboard (8)
```

Cache hits count towards the rate limit.

## Stack

| Concern | Choice | Why |
|---|---|---|
| Runtime | Java 21, Spring Boot 4.2, Spring MVC | Virtual threads handle slow provider calls with plain blocking code |
| Cache, counters, vectors | Redis 8 | Token buckets, exact cache and vector search in one service |
| Keys, request log | Postgres 17, Flyway, `JdbcClient` | Durable, and good at the dashboard's aggregations |
| Embeddings | all-MiniLM-L6-v2, in process | No key, no cost per lookup, no extra network call |
| OpenAI | `RestClient` on the chat completions format | The same adapter can serve other OpenAI-compatible APIs by changing the base URL |
| Tests | JUnit, Testcontainers, mock provider | No provider keys or spending needed |

Packages are by feature under `org.example.llmgateway`: `api`, `provider`, `resilience`, `auth`, `requestlog`,
`limit`, `cache`, `routing`, `dashboard`. Each is created in the stage that needs it.

## Stages

### 1. Unified API and provider adapters
- `POST /v1/chat`: model, messages (system, user, assistant) and max tokens in; text, finish reason, provider, model
  and token usage out.
- A `ChatProvider` interface with two adapters: OpenAI and mock.
- A model catalogue in configuration: gateway model name, provider, provider model ID.
- Provider failures mapped to one error type that says whether a retry makes sense.
- **Done when** changing only `model` in the request moves it between OpenAI and the mock.

Watch for: some models reject settings such as `temperature`, so the adapter must handle what a model does not support.

### 2. Retries and fallback
- Retry timeouts, 429 and 5xx with exponential backoff and jitter, respecting `Retry-After`.
- An ordered fallback chain per model, with an overall deadline for the request.
- A circuit breaker that skips a model or provider that keeps failing.
- Other 4xx errors are returned at once, with no retry.
- **Done when** the mock provider is made to fail and the request still succeeds on the next one.

Real fallback is between OpenAI models. It does not cover an OpenAI-wide outage; that needs a second real provider.

### 3. API keys and request log
- Tables for teams, users, API keys (only the hash is stored) and the request log.
- Admin endpoints to create teams, users and keys.
- Each request is logged with latency, tokens, model, provider and attempts. Prompt text is not stored.
- **Done when** requests can be listed by key, user, team and day.

### 4. Rate limits
- A token bucket per API key in Redis, as a Lua script so it is atomic. Returns 429 with `Retry-After`.
- Capacity and refill rate set per key, with a default.
- If Redis is down, requests go through without a limit.
- **Done when** concurrent requests on one key never exceed its limit.

### 5. Exact cache
- Key: a hash of the normalised request (model, messages, settings) and the team.
- The request log records whether an answer came from the cache.
- TTL by configuration, and a per-request way to bypass the cache.
- Only complete answers are stored, never errors, refusals or truncated ones, nor answers of a fallback model.
- If Redis is down, the request goes to the provider.
- **Done when** a repeated prompt is answered without a provider call and logged as a cache hit.

Entries are per team, so one team's answers never reach another.

### 6. Semantic cache
- Embed the last user message and run a vector search in Redis, filtered by team, model and system prompt.
- Return the cached answer above a similarity threshold.
- Single-turn requests only: "What about the second one?" means something different in every conversation.
- A small set of matching and non-matching prompt pairs to tune the threshold.
- **Done when** the two refund questions match and "How do I cancel a refund?" does not.

Watch for: negations and changed numbers or names score as very similar. A wrong hit is worse than a miss.
Measured during setup against "What's your refund policy?": "How do refunds work?" scores 0.72 and "How do I cancel a
refund?" 0.66. That gap is narrow, so this stage may need a stronger embedding model or a second check on each match.

### 7. Smart routing
- `model: "auto"` picks a cheap or a powerful tier; naming a model always wins.
- Starts with rules: length, code, maths, reasoning words, conversation depth.
- The decision and its reason are logged.
- **Done when** a labelled set of easy and hard prompts routes with an accuracy we have measured.

### 8. Dashboard
- A page served by the gateway: requests, tokens, latency percentiles, cache hit rate and errors, by team, model and time.
- A table of recent requests.
- A Dockerfile for the gateway, so `docker compose up` runs everything.

## Not planned
- Cost tracking and budgets: left out for now. Token counts are logged, so costs can be added later.
- Streaming responses, tool calls and image input.
- A second real provider. The `ChatProvider` interface leaves room for one.
