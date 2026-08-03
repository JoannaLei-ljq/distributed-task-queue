CREATE TABLE jobs (
    id              BIGSERIAL PRIMARY KEY,
    payload         JSONB NOT NULL,
    priority        SMALLINT NOT NULL CHECK (priority BETWEEN 1 AND 5),
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts        INT NOT NULL DEFAULT 0,
    max_retries     INT NOT NULL DEFAULT 3,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at      TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ,
    error_message   TEXT,
    locked_by       VARCHAR(100),
    lock_expires_at TIMESTAMPTZ
);

-- Speeds up the worker's "find highest priority pending job" query
CREATE INDEX idx_jobs_status_priority ON jobs (status, priority, created_at);
