-- Retry backoff support: after a failure, a job stays FAILED and becomes
-- retry-eligible again only once next_attempt_at has passed. Once
-- attempts >= max_retries, the job is routed to DEAD_LETTER instead.
ALTER TABLE jobs ADD COLUMN next_attempt_at TIMESTAMPTZ;
