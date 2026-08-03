package com.joanna.taskqueue.service;

import com.joanna.taskqueue.domain.Job;
import com.joanna.taskqueue.domain.JobStatus;
import com.joanna.taskqueue.repository.JobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Pure unit tests (no Spring context, no database) for the two pieces of
 * JobClaimService that are plain logic: the backoff calculation and the
 * FAILED-vs-DEAD_LETTER branch in fail(). See JobClaimServiceConcurrencyTest
 * for the SELECT ... FOR UPDATE SKIP LOCKED claim(), which needs a real
 * Postgres to prove anything.
 */
@ExtendWith(MockitoExtension.class)
class JobClaimServiceTest {

    private static final long BACKOFF_BASE_SECONDS = 5;
    private static final long BACKOFF_MAX_SECONDS = 300;

    @Mock
    private JobRepository jobRepository;

    private JobClaimService jobClaimService;

    @BeforeEach
    void setUp() {
        jobClaimService = new JobClaimService(jobRepository, 5, BACKOFF_BASE_SECONDS, BACKOFF_MAX_SECONDS);
    }

    @ParameterizedTest
    @CsvSource({
            "1, 5",   // base * 2^0
            "2, 10",  // base * 2^1
            "3, 20",  // base * 2^2
            "4, 40",  // base * 2^3
            "6, 160", // base * 2^5, still under the cap
    })
    void backoffDoublesPerAttemptBeforeHittingTheCap(int attempts, long expectedSeconds) {
        assertThat(jobClaimService.backoff(attempts)).isEqualTo(Duration.ofSeconds(expectedSeconds));
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 8, 50, 1000, Integer.MAX_VALUE})
    void backoffCapsAtBackoffMaxSecondsAndNeverOverflows(int attempts) {
        // At attempts=7, base(5) * 2^6 = 320s would exceed the 300s cap.
        // Attempts up to Integer.MAX_VALUE must not overflow the 1L << shift
        // computation or throw — they should all just clamp to the cap.
        assertThat(jobClaimService.backoff(attempts)).isEqualTo(Duration.ofSeconds(BACKOFF_MAX_SECONDS));
    }

    @Test
    void failRoutesToFailedWithBackoffWhenRetriesRemain() {
        Job job = claimedJob(/* id */ 1L, /* attempts */ 1, /* maxRetries */ 3);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));
        stubSaveToReturnItsArgument();

        jobClaimService.fail(1L, "simulated failure");

        assertThat(job.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(job.getErrorMessage()).isEqualTo("simulated failure");
        assertThat(job.getNextAttemptAt()).isNotNull().isAfter(OffsetDateTime.now());
        assertThat(job.getLockedBy()).isNull();
        assertThat(job.getLockExpiresAt()).isNull();
    }

    @Test
    void failRoutesToDeadLetterOnceMaxRetriesReached() {
        Job job = claimedJob(/* id */ 2L, /* attempts */ 3, /* maxRetries */ 3);
        when(jobRepository.findById(2L)).thenReturn(Optional.of(job));
        stubSaveToReturnItsArgument();

        jobClaimService.fail(2L, "simulated failure");

        assertThat(job.getStatus()).isEqualTo(JobStatus.DEAD_LETTER);
        assertThat(job.getErrorMessage()).isEqualTo("simulated failure");
        assertThat(job.getNextAttemptAt()).isNull();
        assertThat(job.getLockedBy()).isNull();
        assertThat(job.getLockExpiresAt()).isNull();
    }

    private static Job claimedJob(Long id, int attempts, int maxRetries) {
        Job job = new Job();
        job.setId(id);
        job.setPriority(1);
        job.setStatus(JobStatus.RUNNING);
        job.setAttempts(attempts);
        job.setMaxRetries(maxRetries);
        job.setLockedBy("worker-test");
        job.setLockExpiresAt(OffsetDateTime.now().plusMinutes(5));
        return job;
    }

    private void stubSaveToReturnItsArgument() {
        when(jobRepository.save(any(Job.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }
}
