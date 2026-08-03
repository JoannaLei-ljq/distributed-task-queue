package com.joanna.taskqueue.web.dto;

import com.joanna.taskqueue.domain.Job;

import java.time.OffsetDateTime;

public record JobResponse(
        Long id,
        String status,
        int priority,
        int attempts,
        int maxRetries,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt,
        String errorMessage,
        OffsetDateTime nextAttemptAt
) {
    public static JobResponse from(Job job) {
        return new JobResponse(
                job.getId(),
                job.getStatus().name(),
                job.getPriority(),
                job.getAttempts(),
                job.getMaxRetries(),
                job.getCreatedAt(),
                job.getStartedAt(),
                job.getCompletedAt(),
                job.getErrorMessage(),
                job.getNextAttemptAt()
        );
    }
}
