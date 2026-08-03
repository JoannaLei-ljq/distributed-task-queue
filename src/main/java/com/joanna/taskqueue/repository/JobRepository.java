package com.joanna.taskqueue.repository;

import com.joanna.taskqueue.domain.Job;
import com.joanna.taskqueue.domain.JobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface JobRepository extends JpaRepository<Job, Long> {

    // Locks and returns the id of the next claimable job: the oldest,
    // highest-priority PENDING job, a RUNNING job whose lock lease has
    // expired (crashed worker recovery), or a FAILED job whose retry
    // backoff has elapsed. FOR UPDATE SKIP LOCKED lets multiple concurrent
    // workers poll the same table without blocking on or double-claiming a
    // row another worker is already claiming.
    @Query(value = """
            SELECT id FROM jobs
            WHERE status = 'PENDING'
               OR (status = 'RUNNING' AND lock_expires_at < now())
               OR (status = 'FAILED' AND next_attempt_at <= now())
            ORDER BY priority ASC, created_at ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Long> findNextClaimableJobId();

    long countByStatus(JobStatus status);

    @Query(value = """
            SELECT count(*) FROM jobs
            WHERE status = 'COMPLETED' AND completed_at >= now() - make_interval(mins => :minutes)
            """, nativeQuery = true)
    long countCompletedSince(int minutes);

    // FAILED and DEAD_LETTER both represent a failed attempt; last_attempt_at
    // is set on every finished attempt regardless of whether it's retried.
    @Query(value = """
            SELECT count(*) FROM jobs
            WHERE status IN ('FAILED', 'DEAD_LETTER') AND last_attempt_at >= now() - make_interval(mins => :minutes)
            """, nativeQuery = true)
    long countFailedSince(int minutes);

    @Query(value = """
            SELECT AVG(EXTRACT(EPOCH FROM (completed_at - started_at)))
            FROM jobs
            WHERE status = 'COMPLETED'
            """, nativeQuery = true)
    Double averageProcessingSeconds();
}
