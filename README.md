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

## Test

```powershell
.\mvnw test
```

Tests start their own Redis and Postgres containers, so Docker must be running.
