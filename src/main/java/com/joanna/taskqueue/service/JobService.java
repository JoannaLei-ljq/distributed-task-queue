package com.joanna.taskqueue.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.joanna.taskqueue.domain.Job;
import com.joanna.taskqueue.domain.JobStatus;
import com.joanna.taskqueue.repository.JobRepository;
import com.joanna.taskqueue.web.dto.SubmitJobRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

import static net.logstash.logback.argument.StructuredArguments.kv;

@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private static final int MAX_LIST_LIMIT = 100;

    private final JobRepository jobRepository;
    private final ObjectMapper objectMapper;

    public JobService(JobRepository jobRepository, ObjectMapper objectMapper) {
        this.jobRepository = jobRepository;
        this.objectMapper = objectMapper;
    }

    public Job submit(SubmitJobRequest request) {
        Job job = new Job();
        try {
            job.setPayload(objectMapper.writeValueAsString(request.payload()));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid payload JSON", e);
        }
        job.setPriority(request.priority());
        job.setMaxRetries(request.maxRetries() != null ? request.maxRetries() : 3);
        job.setStatus(JobStatus.PENDING);
        Job saved = jobRepository.save(job);
        log.info("job_transition",
                kv("jobId", saved.getId()),
                kv("fromStatus", (Object) null),
                kv("toStatus", JobStatus.PENDING),
                kv("priority", saved.getPriority()),
                kv("maxRetries", saved.getMaxRetries()));
        return saved;
    }

    public Job get(Long id) {
        return jobRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Job not found: " + id));
    }

    public List<Job> listRecent(int limit) {
        int size = Math.min(Math.max(limit, 1), MAX_LIST_LIMIT);
        return jobRepository
                .findAll(PageRequest.of(0, size, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
    }
}
