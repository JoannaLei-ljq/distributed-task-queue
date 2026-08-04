# Distributed Task Queue

A distributed task queue built with Java, Spring Boot, and PostgreSQL — supporting
priority scheduling, safe concurrent job claiming across multiple workers, retries with
exponential backoff, dead-letter routing, and an interactive React dashboard.

## Why build this

I built CareerForge's AI workflows on top of LLM calls that could take anywhere from a
couple seconds to twenty, and sometimes failed outright. I could work around that in
application code, but it bothered me that I couldn't fully explain what a proper queue
does under the hood to handle that reliably: what actually stops two workers from
grabbing the same job, what happens if one dies mid-task, how you retry a failure
without hammering it in a loop forever.

So instead of reaching for Celery or Sidekiq, I built one from scratch — using the same
primitives (Postgres row locking, retry backoff, dead-letter queues) real systems rely
on, so I'd have to actually answer those questions myself.

**Features**
- REST API for submitting, checking, and listing jobs, plus live queue stats
- Safe concurrent claiming via Postgres `SELECT ... FOR UPDATE SKIP LOCKED` — no job is
  ever double-processed, even with multiple workers polling the same table
- Automatic retries with exponential backoff, and dead-letter routing after max retries
- Structured JSON logging on every state transition
- Dockerized: API + 3 worker containers + Postgres via `docker compose up`
- A React dashboard for submitting jobs, tracking one live, and watching queue depth

## Architecture

```
        POST /jobs, GET /jobs/{id}, GET /queue/stats
                          |
                          v
                    +-----------+
                    |    api    |  (worker.enabled=false)
                    +-----------+
                          |
                          v
                    +-----------+
                    | Postgres  |  <-- single source of truth
                    +-----------+
                       ^  ^  ^
                       |  |  |  SELECT ... FOR UPDATE SKIP LOCKED
                 +--------+ +--------+ +--------+
                 |worker-1| |worker-2| |worker-3|
                 +--------+ +--------+ +--------+
```

The API server and the worker pool run the same image, split only by a
`worker.enabled` flag. Workers are stateless and independently poll Postgres, claiming
jobs with `SELECT ... FOR UPDATE SKIP LOCKED` so the row lock — and the exclusivity it
guarantees — lives only as long as one short transaction. Postgres is both the queue
and the coordination mechanism, so there's no separate broker to run.

## Running it

**Full stack (API + 3 workers + Postgres):**
```
docker compose up -d --build
```

**Locally (API + one worker, same process):**
```
docker compose up -d postgres
mvn spring-boot:run
```

**Try it:**
```
curl -X POST http://localhost:8080/jobs \
  -H "Content-Type: application/json" \
  -d '{"payload": {"type": "send_email", "to": "test@example.com"}, "priority": 1, "maxRetries": 3}'

curl http://localhost:8080/jobs/1
curl http://localhost:8080/queue/stats
```

**Dashboard** (with the API running):
```
cd dashboard && npm install && npm run dev
```

> Postgres runs on host port `5434` (not `5432`) to avoid clashing with other local
> Postgres containers. If `mvn compile` fails with missing getters/setters, your
> default JDK is likely newer than Lombok supports as an annotation processor — build
> with `JAVA_HOME` pointed at a JDK 17-21 install instead.

## Project layout

```
src/main/java/com/joanna/taskqueue/
  domain/       Job entity, JobStatus enum
  repository/   claim query, stats queries
  service/      JobService, JobClaimService (claim/complete/fail), WorkerService,
                QueueStatsService
  web/          REST controllers, CorsConfig, DTOs
src/main/resources/
  db/migration/ Flyway migrations
Dockerfile           multi-stage build, same image runs as api or worker
docker-compose.yml   postgres + api + worker-1/2/3
dashboard/           React (Vite) dashboard
```

## Design notes

Postgres does double duty here instead of a separate broker like Redis or Kafka. For a
queue this size, durability and transactional guarantees matter more than raw
throughput, and `SKIP LOCKED` already gives safe concurrent claiming without adding
another moving part to run and monitor.

Claiming and finishing a job run as two separate transactions, not one. The first
version wrapped claim → work → finish into a single transaction, and under Postgres's
default READ COMMITTED isolation that meant the `RUNNING` state was invisible to any
other connection until the whole thing committed — jobs looked like they jumped
straight from `PENDING` to `COMPLETED`. Splitting them fixed it.

Crash recovery doesn't need special-case logic. Claiming sets a lock lease
(`locked_by` + `lock_expires_at`), and a `RUNNING` job whose lease has expired just
becomes claimable again through the same query that finds new `PENDING` jobs.

Retries back off exponentially: `next_attempt_at = now() + backoff`, doubling each
attempt up to a cap, so a flaky job doesn't get hammered in a tight loop.

One bug worth mentioning — `FAILED` isn't actually terminal in this state machine,
since a failed job retries automatically. The dashboard's job-lookup panel originally
treated it as terminal and froze on a stale attempt count while the job kept retrying
behind the scenes. Easy mistake to make, and a good reminder to trace the actual state
machine instead of assuming.

## License

MIT — see `LICENSE`.
