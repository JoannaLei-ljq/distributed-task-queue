package com.joanna.taskqueue.domain;

public enum JobStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    DEAD_LETTER
}
