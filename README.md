# Distributed Task Queue

A distributed task queue supporting priority scheduling, safe concurrent job claiming,
retries with exponential backoff, dead-letter routing for permanently failed jobs, and
basic observability — built with Java 17, Spring Boot, and PostgreSQL.

## Status: Weeks 1-4 complete

- `POST /jobs`, `GET /jobs/{id}`, `GET /jobs?limit=`, `GET /queue/stats` — all working
  against Postgres
- Job state machine: `PENDING -> RUNNING -> COMPLETED | FAILED -> DEAD_LETTER`, fully
  implemented and verified, including retries and dead-lettering
- Safe concurrent claiming via `SELECT ... FOR UPDATE SKIP LOCKED` — verified with 3
  concurrent worker instances against the same table, no job ever double-processed
- Structured JSON logs on every state transition
- Full stack (API + 3 workers + Postgres) runs via `docker compose up`, verified from a
  clean volume
- An interactive React dashboard (`dashboard/`) — live stats/chart, a submit-job form,
  job lookup by id, and a recent-jobs feed — Week 4's stretch goal (picked over Redis
  caching and a load test)

Not done, by choice: the other two Week 4 stretch options (Redis caching, a `wrk`/`hey`
load test) — the plan was to pick one stretch goal, not build all three.

## Architecture

Three components:

1. **API server** — accepts job submissions, exposes status and stats endpoints. Runs
   with `worker.enabled=false` so it never competes with workers for jobs.
2. **Worker pool** — N independent, stateless processes (the `worker-1/2/3` services in
   `docker-compose.yml`), each running the same image with `worker.enabled=true`. Every
   worker polls Postgres on its own schedule, claims the next job with
   `SELECT ... FOR UPDATE SKIP LOCKED`, executes it, and updates its status. Because the
   row lock is scoped to a single short transaction (see `JobClaimService`), multiple
   workers can poll the same table concurrently without ever claiming the same row —
   this is what makes the pool horizontally scalable.
3. **PostgreSQL** — single source of truth for job state. It's both the queue and the
   coordination mechanism (row-level locking replaces a separate broker), which keeps
   the system simple while still being safe under concurrency.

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

## Prerequisites

- Java 17+ (see the JDK/Lombok note below if `mvn compile` fails with missing
  getters/setters)
- Maven 3.9+
- Docker + Docker Compose

## Running it locally (API + one worker, same process)

1. Start Postgres:
   ```
   docker compose up -d postgres
   ```

2. Run the app (Flyway applies all migrations automatically on startup):
   ```
   mvn spring-boot:run
   ```

3. Submit a job:
   ```
   curl -X POST http://localhost:8080/jobs \
     -H "Content-Type: application/json" \
     -d '{"payload": {"type": "send_email", "to": "test@example.com"}, "priority": 1, "maxRetries": 3}'
   ```

4. Check its status (swap in the `id` returned above — watch it go
   `PENDING` -> `RUNNING` -> `COMPLETED`/`FAILED` within a couple seconds):
   ```
   curl http://localhost:8080/jobs/1
   ```

5. Check queue-wide stats:
   ```
   curl http://localhost:8080/queue/stats
   ```

> Postgres is remapped to host port `5434` (not the default `5432`) to avoid clashing
> with other local Postgres containers. If `docker compose up` fails with "port is
> already allocated," something else on your machine owns `5432`/`5433`/`5434` — free
> one of those or edit the port mapping in `docker-compose.yml` and the datasource URL
> in `application.yml` together.

### JDK/Lombok note

If `mvn compile` fails with `cannot find symbol` errors for getters/setters that Lombok
should generate, your default JDK is likely newer than what the pinned Lombok version
(1.18.34, via the Spring Boot 3.3.4 parent) supports as an annotation processor — it
silently skips code generation instead of erroring. Point `JAVA_HOME` at a JDK 17-21
build and rebuild.

## Running the full system (API + 3 workers + Postgres)

```
docker compose up -d --build
```

This builds one image (see `Dockerfile`) and runs it five times: once as `postgres`,
once as `api` (port `8080` exposed, polling disabled), and three times as independent
workers (`worker-1/2/3`, polling enabled, no exposed port — they only need to reach
Postgres). Submit a job the same way as above; any of the three workers may pick it up.

To confirm which worker claimed a given job, check the structured logs:
```
docker compose logs worker-1 worker-2 worker-3 | grep '"toStatus":"RUNNING"'
```

To tear down and start over from a clean database:
```
docker compose down -v
```

## Running the dashboard

A small React app (`dashboard/`, Vite + recharts), not view-only — it can submit jobs
and look them up, not just watch the aggregate numbers:

- **Live stats + chart**: 5 tiles (pending, in-flight, completed/failed in the last 5
  min, avg processing time) plus a line chart of pending/in-flight over time. Polls
  `GET /queue/stats` every 2s; the chart is a live view only (data since the page was
  opened), not a persisted metrics history.
- **Submit a job**: a form for payload (JSON), priority, and max retries, calling
  `POST /jobs`. On success it auto-populates the job lookup panel with the new job's id.
- **Look up a job**: search by id, calling `GET /jobs/{id}`, polling every 2s until the
  job reaches `COMPLETED` or `DEAD_LETTER` — `FAILED` is deliberately not treated as
  terminal here, since a failed job retries automatically after its backoff window.
- **Recent jobs feed**: a live table of the last 20 jobs (newest first, via the new
  `GET /jobs?limit=` endpoint), color-coded by status. Clicking a row jumps the lookup
  panel to that job.

With the API running (either `mvn spring-boot:run` or `docker compose up`, both expose
port `8080`):
```
cd dashboard
npm install
npm run dev
```
Then open the printed localhost URL (Vite's default is `http://localhost:5173`). If
the API isn't on `localhost:8080`, copy `.env.example` to `.env.local` and set
`VITE_API_URL`.

The backend's CORS config (`CorsConfig.java`) allows any `localhost` origin for `GET`
and `POST`, which is what lets the dashboard's dev server call the API across ports.

## Project layout

```
src/main/java/com/joanna/taskqueue/
  domain/       Job entity, JobStatus enum
  repository/   Spring Data JPA repository (claim query, stats queries)
  service/      JobService (submit/get/list), JobClaimService (claim/complete/fail —
                owns the transactional boundaries), WorkerService (polling loop),
                QueueStatsService
  web/          REST controllers (JobController, QueueStatsController), CorsConfig,
                DTOs, exception handler
src/main/resources/
  application.yml
  logback-spring.xml                          structured JSON logging config
  db/migration/V1__create_jobs_table.sql      Flyway
  db/migration/V2__add_job_retry_backoff.sql
  db/migration/V3__add_job_last_attempt_at.sql
Dockerfile           multi-stage build, same image runs as api or worker
docker-compose.yml   postgres + api + worker-1/2/3
dashboard/           React (Vite) dashboard — stats/chart, submit form, job lookup,
                     recent-jobs feed
```

## Design notes (interview talking points)

- **Why Postgres instead of Redis/Kafka/SQS:** durability and transactional guarantees
  matter more than raw throughput for this use case, and `SELECT ... FOR UPDATE SKIP
  LOCKED` gives safe concurrent claiming without a separate broker.
- **How `SKIP LOCKED` prevents double-processing:** each worker's claim (query +
  status update) runs in one short transaction (`JobClaimService.claim`). Postgres
  holds the row lock for the transaction's lifetime; other workers' `SKIP LOCKED`
  queries simply skip a row that's currently locked instead of blocking on it. Verified
  by running 3 concurrent worker instances against 90 jobs and confirming every job's
  `attempts` counter was exactly 1 (no job claimed twice).
- **Why claim and finish are separate transactions, not one:** an earlier version
  wrapped claim -> simulate work -> finish in a single transaction. Under Postgres's
  default READ COMMITTED isolation, that meant the `RUNNING` status was never visible
  to another connection until the whole transaction committed — jobs appeared to jump
  straight from `PENDING` to `COMPLETED`/`FAILED`. Splitting claim/finish into their own
  short transactions (`JobClaimService`) fixed that.
- **Crash recovery:** claiming sets `locked_by` + `lock_expires_at` (a ~5 min lease). A
  `RUNNING` job whose lease has expired is treated as claimable again by the same query
  that finds `PENDING` jobs — a crashed worker's job gets picked up by a live one
  without any special-cased recovery logic.
- **Retry backoff:** a failed job gets `next_attempt_at = now() + backoff`, where
  backoff doubles per attempt (base/max configurable). It only becomes claimable again
  once that elapses, so failures don't get hammered in a tight retry loop. Once
  `attempts >= max_retries`, the next failure routes to `DEAD_LETTER` instead.
- **Payload as `jsonb`:** arbitrary job data can be queried later without a schema
  migration.
- **Priority + creation time as the ordering key:** older high-priority jobs don't
  starve behind newer ones at the same priority.
- **API/worker split:** `worker.enabled` is a real `@ConditionalOnProperty` gate, not
  just documentation — the `api` container genuinely never runs the polling loop, and
  the `worker-N` containers genuinely never need their HTTP port exposed.
- **Scaling further:** partition the claim query by priority band across worker pools,
  add a read replica for `/queue/stats` once it's under real load, or move to
  Kafka/SQS if throughput requirements grow past what a single Postgres table can
  serialize through row locks.
- **`FAILED` is not terminal, and the dashboard almost got that wrong:** the job lookup
  panel originally stopped polling on `COMPLETED`, `FAILED`, or `DEAD_LETTER`. That's
  wrong — a `FAILED` job retries automatically after its backoff window, so treating it
  as terminal froze the UI on a stale attempt count while the job kept retrying in the
  background (caught by comparing the frozen lookup panel against the independently
  polled recent-jobs table, which showed a higher `attempts` count for the same job).
  Fixed by dropping `FAILED` from the frontend's terminal-status list — only
  `COMPLETED` and `DEAD_LETTER` are genuinely final.

## License

MIT — see `LICENSE`.
