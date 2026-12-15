# LLM Gateway

A proxy in front of several model APIs: one request format, with fallback, caching, rate limits, routing and a
dashboard. The stages and their status are in [docs/PLAN.md](docs/PLAN.md).

## Run it

Needs JDK 21 and Docker. Maven uses `JAVA_HOME`, so point that at a JDK 21 first (PowerShell):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
Copy-Item .env.example .env        # optional: change ports, add your OpenAI key
docker compose up -d --wait        # Redis on 6380, Postgres on 5433
.\mvnw spring-boot:run             # gateway on http://localhost:8088
```

Check it with `curl.exe http://localhost:8088/actuator/health`.

## Use it

```powershell
$body = @{ model = "mock"; messages = @(@{ role = "user"; content = "What is the capital of France?" }) } | ConvertTo-Json -Depth 5
Invoke-RestMethod http://localhost:8088/v1/chat -Method Post -ContentType "application/json" -Body $body
```

| Request field | |
|---|---|
| `model` | `fast`, `balanced`, `powerful` (OpenAI) or `mock`. Defined in `application.yml` |
| `messages` | `role` is `system`, `user` or `assistant`; the last one must be from `user` |
| `maxTokens` | Optional. Includes hidden reasoning tokens, so a low limit can leave `content` empty |

`finishReason` in the response is `stop`, `length` (cut off by the limit), `refusal` or `other`. Errors are
`application/problem+json` with an explanation in `detail`.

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
