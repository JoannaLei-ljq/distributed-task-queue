package com.joanna.taskqueue.service;

import com.joanna.taskqueue.domain.Job;
import com.joanna.taskqueue.domain.JobStatus;
import com.joanna.taskqueue.repository.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static net.logstash.logback.argument.StructuredArguments.kv;

/**
 * Owns the transactional boundaries around claiming and finishing a job.
 * Kept separate from WorkerService so @Transactional actually applies —
 * calling an annotated method on `this` from within the same class bypasses
 * Spring's proxy (self-invocation) and the transaction would silently not
 * start.
 *
 * Claiming uses SELECT ... FOR UPDATE SKIP LOCKED (see
 * JobRepository#findNextClaimableJobId) so multiple concurrent workers can
 * poll the same table without double-claiming a row: the row lock is held
 * for the lifetime of this @Transactional method, and other workers'
 * SKIP LOCKED queries simply skip past a row that's currently locked.
 *
 * State machine: PENDING -> RUNNING -> COMPLETED | FAILED -> DEAD_LETTER.
 * A FAILED job becomes retry-eligible again once next_attempt_at elapses
 * (exponential backoff), unless attempts has reached max_retries, in which
 * case it's routed to DEAD_LETTER instead.
 */
@Service
public class JobClaimService {

    private static final Logger log = LoggerFactory.getLogger(JobClaimService.class);

    private final JobRepository jobRepository;
    private final String workerId = "worker-" + UUID.randomUUID();
    private final long lockLeaseMinutes;
    private final long backoffBaseSeconds;
    private final long backoffMaxSeconds;

    public JobClaimService(JobRepository jobRepository,
                            @Value("${worker.lock-lease-minutes:5}") long lockLeaseMinutes,
                            @Value("${worker.backoff-base-seconds:5}") long backoffBaseSeconds,
                            @Value("${worker.backoff-max-seconds:300}") long backoffMaxSeconds) {
        this.jobRepository = jobRepository;
        this.lockLeaseMinutes = lockLeaseMinutes;
        this.backoffBaseSeconds = backoffBaseSeconds;
        this.backoffMaxSeconds = backoffMaxSeconds;
    }

    @Transactional
    public Optional<Job> claim() {
        return jobRepository.findNextClaimableJobId().map(id -> {
            Job job = jobRepository.findById(id).orElseThrow();
            JobStatus fromStatus = job.getStatus();
            job.setStatus(JobStatus.RUNNING);
            job.setStartedAt(OffsetDateTime.now());
            job.setAttempts(job.getAttempts() + 1);
            job.setLockedBy(workerId);
            job.setLockExpiresAt(OffsetDateTime.now().plusMinutes(lockLeaseMinutes));
            job.setNextAttemptAt(null);
            Job saved = jobRepository.save(job);
            log.info("job_transition",
                    kv("jobId", saved.getId()),
                    kv("fromStatus", fromStatus),
                    kv("toStatus", saved.getStatus()),
                    kv("attempt", saved.getAttempts()),
                    kv("priority", saved.getPriority()),
                    kv("workerId", workerId));
            return saved;
        });
    }

    @Transactional
    public void complete(Long jobId) {
        Job job = jobRepository.findById(jobId).orElseThrow();
        job.setStatus(JobStatus.COMPLETED);
        job.setCompletedAt(OffsetDateTime.now());
        job.setLastAttemptAt(job.getCompletedAt());
        job.setErrorMessage(null);
        clearLock(job);
        Job saved = jobRepository.save(job);
        log.info("job_transition",
                kv("jobId", saved.getId()),
                kv("fromStatus", JobStatus.RUNNING),
                kv("toStatus", JobStatus.COMPLETED),
                kv("attempt", saved.getAttempts()));
    }

    @Transactional
    public void fail(Long jobId, String errorMessage) {
        Job job = jobRepository.findById(jobId).orElseThrow();
        job.setErrorMessage(errorMessage);
        job.setLastAttemptAt(OffsetDateTime.now());
        clearLock(job);
        if (job.getAttempts() >= job.getMaxRetries()) {
            job.setStatus(JobStatus.DEAD_LETTER);
            job.setNextAttemptAt(null);
            Job saved = jobRepository.save(job);
            log.warn("job_transition",
                    kv("jobId", saved.getId()),
                    kv("fromStatus", JobStatus.RUNNING),
                    kv("toStatus", JobStatus.DEAD_LETTER),
                    kv("attempt", saved.getAttempts()),
                    kv("maxRetries", saved.getMaxRetries()),
                    kv("errorMessage", errorMessage));
        } else {
            job.setStatus(JobStatus.FAILED);
            job.setNextAttemptAt(OffsetDateTime.now().plus(backoff(job.getAttempts())));
            Job saved = jobRepository.save(job);
            log.warn("job_transition",
                    kv("jobId", saved.getId()),
                    kv("fromStatus", JobStatus.RUNNING),
                    kv("toStatus", JobStatus.FAILED),
                    kv("attempt", saved.getAttempts()),
                    kv("nextAttemptAt", saved.getNextAttemptAt()),
                    kv("errorMessage", errorMessage));
        }
    }

    private void clearLock(Job job) {
        job.setLockedBy(null);
        job.setLockExpiresAt(null);
    }

    // Package-private (not private) so JobClaimServiceTest can assert on it
    // directly instead of only inferring its behavior from fail()'s side effects.
    Duration backoff(int attempts) {
        long shift = Math.min(attempts - 1, 30); // guard against overflow on 1L << n
        long seconds = Math.min(backoffMaxSeconds, backoffBaseSeconds * (1L << shift));
        return Duration.ofSeconds(seconds);
    }
}
