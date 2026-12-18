# LLM Gateway

A proxy in front of several model APIs: one request format, with fallback, caching, rate limits, routing and a
dashboard. The stages and their status are in [docs/PLAN.md](docs/PLAN.md).

## Run it

Needs JDK 21 and Docker. Maven uses `JAVA_HOME`, so point that at a JDK 21 first (PowerShell):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
Copy-Item .env.example .env        # then set GATEWAY_ADMIN_KEY, and OPENAI_API_KEY for real models
docker compose up -d --wait        # Redis on 6380, Postgres on 5433
.\mvnw spring-boot:run             # gateway on http://localhost:8088
```

Check it with `curl.exe http://localhost:8088/actuator/health`.

To run the gateway in Docker too, with no JDK needed, use `docker compose --profile app up -d --build`. It reads
`GATEWAY_ADMIN_KEY` and `OPENAI_API_KEY` from `.env`; the image never contains them. Stop a gateway started from the
IDE first, since both use port 8088.

## Dashboard

Open http://localhost:8088 and sign in with the admin key. It shows, for the last hour, day, week or 30 days, and for
one team or all:

- requests, cache hit rate, failures, rejections (such as rate limits), tokens, and model response times
- requests over time, split into answered by a model and from the cache
- requests not answered over time, and response times (median and 95th percentile)
- totals by model and by team, and the latest 50 requests

Response times only count answers from a model, so cache hits don't make them look faster. It refreshes every 30
seconds. The key is kept until the browser tab is closed. The figures come from `GET /admin/stats?hours=24&teamId=1`.

## Create an API key

Every call to `/v1/chat` needs an API key, and keys are created with the admin key from `.env`:

```powershell
$admin = @{ Authorization = "Bearer <your GATEWAY_ADMIN_KEY>" }
$team = Invoke-RestMethod http://localhost:8088/admin/teams -Method Post -Headers $admin -ContentType "application/json" -Body '{"name": "my-team"}'
$key = Invoke-RestMethod "http://localhost:8088/admin/teams/$($team.id)/keys" -Method Post -Headers $admin -ContentType "application/json" -Body '{"name": "my-app"}'
$key.secret                        # shown only this once, so save it
```

| Admin endpoint | |
|---|---|
| `GET`, `POST /admin/teams` | List or create teams |
| `GET`, `POST /admin/teams/{id}/users` | List or create users in a team |
| `GET`, `POST /admin/teams/{id}/keys` | List or create keys. Add `userId` to tie a key to one user |
| `PUT /admin/keys/{id}/limit` | Set the key's rate limit, such as `{"requestsPerMinute": 120, "burst": 20}`. `{}` restores the default |
| `DELETE /admin/keys/{id}` | Revoke a key |
| `GET /admin/requests` | Request log, newest first. Filters: `teamId`, `userId`, `keyId`, `day` (UTC), `limit` |
| `GET /admin/stats` | Figures for the dashboard. `hours` (1 to 720, default 24), `teamId` |

The log holds models, tokens, attempts, status and latency, but never prompts or answers.

## Use it

```powershell
$body = @{ model = "mock"; messages = @(@{ role = "user"; content = "What is the capital of France?" }) } | ConvertTo-Json -Depth 5
Invoke-RestMethod http://localhost:8088/v1/chat -Method Post -Headers @{ Authorization = "Bearer $($key.secret)" } -ContentType "application/json" -Body $body
```

| Request field | |
|---|---|
| `model` | `fast`, `balanced`, `powerful` (OpenAI), `mock`, or `auto` to let the gateway choose. Defined in `application.yml` |
| `messages` | `role` is `system`, `user` or `assistant`; the last one must be from `user` |
| `cache` | Optional. `false` gives a fresh answer, which is not saved either |
| `maxTokens` | Optional. Includes hidden reasoning tokens, so a low limit can leave `content` empty |

`finishReason` in the response is `stop`, `length` (cut off by the limit), `refusal` or `other`. Errors are
`application/problem+json` with an explanation in `detail`.

### Smart routing

With `model = "auto"`, easy prompts go to `fast` and hard ones to `powerful`. Rules look at the wording: code, maths,
debugging, design, analysis, several constraints, or a lot of text make a prompt hard. Follow-ups to a hard message stay
on `powerful`. `model` in the response says what was chosen, and `routing` in the request log says why.

The rules judge 78 of 80 labelled prompts correctly (39 of 40 they were written with, 39 of 40 held back). Casually
worded prompts do much worse: of 12 tried in the running gateway, about 6 were routed well. The usual mistake is a hard
question in everyday words, such as "can you make my react page load faster", going to `fast`. The rules know English
only, so prompts in other languages mostly go to `fast` too. Name a model when the quality of the answer matters. Both
models are under `gateway.routing` in `application.yml`.

### Cache

An identical request from the same team gets the saved answer for an hour, without calling a model. `cache` in the
response is `exact` for a saved answer, `miss` if a model was called, or `bypass`. Identical means the same model,
messages and `maxTokens`. Answers are never shared between teams, and refusals, truncated answers and answers of a
fallback model are not saved.

Saved answers are readable text in Redis until they expire. The time is `gateway.cache.ttl` in `application.yml`.

### Rate limits

Each key may make 60 requests per minute, and up to 10 at once after a quiet period. Over the limit, the gateway
answers 429, and `Retry-After` says how many seconds to wait. Every request with a valid key counts, even an invalid
one. The default is under `gateway.rate-limit` in `application.yml`.

If Redis is down, requests are let through without a limit.

### When a model fails

Timeouts, rate limits and server errors are retried, then the model's `fallbacks` are tried in order. `model` in the
response says which one answered. If all of them fail, you get the error of the model you asked for. Other errors, such
as an invalid request or a wrong key, are returned at once.

A model that fails 5 times in a row is skipped for 30 seconds. This is tracked in memory, per gateway process.

To see it work without a key, send `model = "mock-failing"`: it always fails, and `mock` answers instead. The limits
are under `gateway.resilience` in `application.yml`.

## Test

```powershell
.\mvnw test
```

Tests start their own Redis and Postgres containers, so Docker must be running.
