-- Tracks when a job last finished an attempt (success or failure), regardless
-- of whether it's retry-eligible. Used by GET /queue/stats to compute
-- failed/dead-lettered counts over a recent time window; completed_at already
-- serves that purpose for successful completions.
ALTER TABLE jobs ADD COLUMN last_attempt_at TIMESTAMPTZ;
