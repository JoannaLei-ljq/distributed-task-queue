package com.joanna.taskqueue.service;

import com.joanna.taskqueue.domain.Job;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Random;

/**
 * Single-threaded polling loop, safe to run as multiple concurrent
 * instances: claiming uses SELECT ... FOR UPDATE SKIP LOCKED (see
 * JobClaimService), so N of these polling the same table never double-claim
 * a job. Disabled via worker.enabled=false for an API-only deployment that
 * shouldn't also poll (see docker-compose.yml's "api" service).
 */
@Service
@ConditionalOnProperty(prefix = "worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WorkerService {

    private final JobClaimService jobClaimService;
    private final Random random = new Random();

    public WorkerService(JobClaimService jobClaimService) {
        this.jobClaimService = jobClaimService;
    }

    @Scheduled(fixedDelayString = "${worker.poll-interval-ms:2000}")
    public void pollAndProcess() {
        jobClaimService.claim().ifPresent(this::process);
    }

    private void process(Job job) {
        try {
            Thread.sleep(500 + random.nextInt(1000)); // simulated work
            boolean success = random.nextDouble() > 0.2; // ~80% success for now
            if (success) {
                jobClaimService.complete(job.getId());
            } else {
                jobClaimService.fail(job.getId(), "Simulated failure");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            jobClaimService.fail(job.getId(), "Interrupted");
        }
    }
}
