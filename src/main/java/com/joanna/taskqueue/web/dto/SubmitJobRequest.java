package com.joanna.taskqueue.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

public record SubmitJobRequest(
        @NotNull Map<String, Object> payload,
        @Min(1) @Max(5) int priority,
        Integer maxRetries
) {}
