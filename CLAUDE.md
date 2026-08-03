# Project Context for Claude Code

This is a **distributed task queue** — a self-directed systems project exploring
priority scheduling, concurrency control under contention, and fault-tolerant job
processing with PostgreSQL. `PLAN.md` and `TASKS.md` are local planning notes (not
committed to this repo) with the full design rationale and a live checklist of what's
built and verified — check items off there as work happens, not just written.

## Current status: Weeks 1-4 done (all MVP + one stretch goal)

Week 1 (foundations) is complete and verified:
- `POST /jobs`, `GET /jobs/{id}` working against Postgres
- Flyway migration creates the `jobs` table
- A single-threaded `@Scheduled` worker (`WorkerService`) polls for the oldest
  highest-priority claimable job, simulates execution (sleep + random pass/fail),
  updates status to `COMPLETED`/`FAILED`
- Verified via curl: `POST /jobs` -> worker processes it -> `GET /jobs/{id}` shows
  PENDING -> RUNNING -> COMPLETED/FAILED live

Week 2 (concurrency & fault tolerance) is complete and verified:
- `JobRepository.findNextClaimableJobId` is a native `SELECT ... FOR UPDATE SKIP LOCKED`
  query (`JobRepository.java`), replacing the old unsafe derived query. Claiming and
  finishing each run in their own short transaction (`JobClaimService.java`) so the
  `RUNNING` state is actually visible to outside readers, not hidden inside one long
  transaction.
- Lock lease: `locked_by` + `lock_expires_at` (~5 min, configurable) set on claim;
  a `RUNNING` job whose lease has expired is reclaimed by the query above.
- Verified with 3 concurrent worker instances against the same table (90 jobs): every
  job claimed exactly once, confirmed via `attempts` counts and claim logs. Also
  verified crash recovery by manually stubbing a `RUNNING` job with an expired lease
  and confirming a live worker reclaimed it.
- Exponential backoff: a `FAILED` job carries `next_attempt_at` and only becomes
  claimable again once it elapses (base/max configurable via
  `worker.backoff-base-seconds` / `worker.backoff-max-seconds`).
- `DEAD_LETTER`: once `attempts >= max_retries`, a failure routes there instead of
  back to `FAILED`. Verified both paths — retries cycling through backoff until
  success, and immediate dead-lettering at `max_retries: 1`.
- Schema change went through `V2__add_job_retry_backoff.sql` (adds `next_attempt_at`);
  `V1` was left untouched per convention.

Week 3 (observability, Docker, polish) is complete and verified:
- `GET /queue/stats` (`QueueStatsController` / `QueueStatsService`) returns pending and
  in-flight counts, completed/failed counts over the last 5 minutes, and avg processing
  time — backed by native queries in `JobRepository`, using a new `last_attempt_at`
  column (`V3__add_job_last_attempt_at.sql`) to time-window failed/dead-lettered jobs.
- Structured JSON logging via `logstash-logback-encoder` (`logback-spring.xml`); every
  state transition (`job_transition`) logs jobId, fromStatus, toStatus, and relevant
  context (attempt, workerId, nextAttemptAt, errorMessage, etc.) as real JSON fields,
  not string interpolation — verified by parsing log lines as JSON and tracing a job's
  full lifecycle through them.
- `worker.enabled` is now a real `@ConditionalOnProperty` gate on `WorkerService`, not
  dead config — verified an instance started with `worker.enabled=false` never picks up
  a job.
- `Dockerfile`: multi-stage build (Maven build stage, `eclipse-temurin:21-jre-alpine`
  runtime), same image reused for both API and worker roles.
- `docker-compose.yml` extended to `postgres` + `api` (port 8080 exposed,
  `worker.enabled=false`) + `worker-1/2/3` (no exposed port, `worker.enabled=true`).
  Verified with `docker compose down -v && docker compose up -d --build` (fully wiped
  volume): all 3 migrations reapplied from scratch, a submitted job completed, and a
  15-job batch was distributed across all 3 worker containers (confirmed via structured
  logs) with the queue fully draining.
- README finalized with architecture diagram, local + Docker Compose run instructions,
  and interview-ready design-decision notes.

Week 4 (optional stretch, pick one) is complete — chose the React dashboard:
- `dashboard/` is a separate Vite + React app (not part of the Maven build) that polls
  `GET /queue/stats` every 2s and renders queue depth (pending/in-flight) as a live
  line chart via `recharts`, plus stat tiles for the snapshot numbers. It's a live view
  only — no persisted history table on the backend, which was a deliberate scope call
  for a stretch goal.
- New backend piece: `CorsConfig.java` allows `GET`/`POST` from any `localhost` origin
  so the Vite dev server (a different port) can call the API.
- Verified in-browser via the Browser tool: submitted a 25-job batch and watched the
  chart spike and drain live, including visible bumps in the "in flight" line from the
  3-worker pool; checked for console errors (none) and confirmed the layout holds up at
  mobile width.
- The other two Week 4 options (Redis caching, `wrk`/`hey` load test) were deliberately
  not built — `PLAN.md` calls for picking one.

Follow-up (user-requested, beyond the original Week 4 scope): made the dashboard
interactive instead of view-only.
- New endpoint `GET /jobs?limit=` (`JobService.listRecent`, default 20, capped at 100,
  newest first) backs a live recent-jobs feed table.
- `SubmitJobForm.jsx` (`POST /jobs`) and `JobLookup.jsx` (`GET /jobs/{id}`, polls until
  terminal) added to the dashboard; submitting auto-populates the lookup panel.
- Found and fixed a real bug while verifying this in-browser: the lookup panel's
  `TERMINAL_STATUSES` list originally included `FAILED`, so it stopped polling there —
  but `FAILED` isn't actually terminal in this state machine (it retries after
  backoff), so the panel froze on a stale attempt count while the job kept retrying
  server-side. Caught by comparing the frozen panel against the independently-polled
  recent-jobs table showing a higher `attempts` count for the same job id. Fixed in
  `dashboard/src/api.js` by dropping `FAILED` from `TERMINAL_STATUSES` (only
  `COMPLETED`/`DEAD_LETTER` are final) — verified live afterward by watching a job
  cycle through two `FAILED` retries to a final `COMPLETED` without the panel freezing.

Follow-up (user-requested): automated test coverage. Prior concurrency proof was
manual/log-based only; there was no `src/test` at all despite `spring-boot-starter-test`
being a dependency.
- Added `org.testcontainers:junit-jupiter` + `org.testcontainers:postgresql` (test
  scope; `testcontainers-bom` pinned to 1.20.4 in `dependencyManagement`, above
  `<dependencies>` per POM element ordering).
- `JobClaimServiceTest` (pure unit, Mockito, no Spring context): 12/12 passing, genuinely
  run. Covers `backoff()` (made package-private for testability — doubling per attempt,
  caps at `backoffMaxSeconds`, no overflow up to `Integer.MAX_VALUE`) and `fail()`'s
  FAILED-vs-DEAD_LETTER branching.
- `JobClaimServiceConcurrencyTest` (`@SpringBootTest`, manual Testcontainers lifecycle —
  see below): seeds 100 PENDING jobs, fires 100 concurrent `claim()` calls from an
  8-thread pool against a real Postgres container, asserts every job claimed exactly
  once. Written correctly — standard pattern — but **not yet successfully run on this
  machine**. Root-caused via raw packet capture (bridged the docker socket over plain
  TCP with `socat`, diffed `curl`'s request against docker-java's): Testcontainers'
  connectivity probe always sends `GET /v1.32/info` (hardcoded across every
  Testcontainers version tried — 1.19.8, 1.20.1, 1.20.4), and this machine's Docker
  Desktop (4.71.0, Engine 29.4.1, `MinAPIVersion: 1.40`) returns a malformed empty body
  with a 400 status for any request below its minimum API version, instead of the
  normal version-mismatch error. Confirmed it's the daemon itself misbehaving, not a
  config issue — same broken response over a raw TCP relay with zero Docker-specific
  proxying in the path. Should pass unmodified in a standard CI environment or a
  different Docker Desktop build.
- Because of that, the test manages its Postgres container manually in `@BeforeAll`
  (not via `@Testcontainers`/`@Container`, whose own `beforeAll` callback would try to
  start the container before any guard of ours could run) and guards startup with
  `Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable())` —
  Testcontainers' own documented pattern for this exact situation. Result: `mvn test`
  on this machine reports **BUILD SUCCESS** (12/12 unit tests genuinely passing, this
  class cleanly self-skips with the reason printed) instead of failing the whole build
  over an environment issue outside the code's control.
- `TASKS.md`'s Week 2 "no job ever processed twice" line now points at this test as the
  intended source of truth, while being explicit that it hasn't actually run
  successfully here yet — the original manual verification (3 live workers, 90 jobs,
  see above) still stands as the evidence backing that claim in the meantime.

Nothing left in the build plan. Any further work is genuinely optional (getting the
concurrency test actually running on this machine — likely needs a Docker Desktop
version change — the other two Week 4 stretch options, a retry button for
dead-lettered jobs, or polish beyond what's in `TASKS.md`).

## Tech stack & conventions

- Backend: Java 17, Spring Boot 3.3.4, PostgreSQL, Flyway, Lombok
- Dashboard (`dashboard/`, separate from the Maven build): React 19, Vite, recharts
- Package root: `com.joanna.taskqueue`
  - `domain/` — JPA entities, enums
  - `repository/` — Spring Data repositories
  - `service/` — `JobService` (submit/get/list), `JobClaimService`
    (claim/complete/fail — owns transactional boundaries + structured logging),
    `WorkerService` (polling loop), `QueueStatsService`
  - `web/` — REST controllers (`JobController`, `QueueStatsController`), `CorsConfig`,
    DTOs (records), exception handling
- Schema changes go through new Flyway migrations in `src/main/resources/db/migration/`
  (never edit `V1__create_jobs_table.sql` after it's been applied — add `V2__...`, etc.)
- Job state machine: `PENDING -> RUNNING -> COMPLETED | FAILED -> DEAD_LETTER`

## Running it

```
docker compose up -d       # starts Postgres (host port 5434, remapped from the
                            # default 5432 to avoid clashing with an unrelated
                            # local Postgres container)
mvn spring-boot:run        # Flyway auto-applies migrations on boot
```

Note: this machine's default JDK (via `JAVA_HOME`) is newer than what the pinned
Lombok version (1.18.34, via the Spring Boot 3.3.4 parent) supports as an annotation
processor — it silently skips code generation instead of erroring, which looks like
missing getters/setters. Build with `JAVA_HOME` pointed at Temurin 21 instead.

## Keep in mind

Every claim about what's built needs to be literally true of the shipped code —
verified by actually running it, not just written down. Don't mark something done in
`TASKS.md` until you've seen it work.
