package com.joanna.taskqueue.service;

import com.joanna.taskqueue.domain.JobStatus;
import com.joanna.taskqueue.repository.JobRepository;
import com.joanna.taskqueue.web.dto.QueueStatsResponse;
import org.springframework.stereotype.Service;

@Service
public class QueueStatsService {

    private static final int RECENT_WINDOW_MINUTES = 5;

    private final JobRepository jobRepository;

    public QueueStatsService(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    public QueueStatsResponse getStats() {
        return new QueueStatsResponse(
                jobRepository.countByStatus(JobStatus.PENDING),
                jobRepository.countByStatus(JobStatus.RUNNING),
                jobRepository.countCompletedSince(RECENT_WINDOW_MINUTES),
                jobRepository.countFailedSince(RECENT_WINDOW_MINUTES),
                jobRepository.averageProcessingSeconds()
        );
    }
}
