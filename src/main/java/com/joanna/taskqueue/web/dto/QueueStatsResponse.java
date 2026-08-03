package com.joanna.taskqueue.web.dto;

public record QueueStatsResponse(
        long pending,
        long inFlight,
        long completedLastFiveMinutes,
        long failedLastFiveMinutes,
        Double avgProcessingTimeSeconds
) {}
