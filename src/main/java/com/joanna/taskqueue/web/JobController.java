package com.joanna.taskqueue.web;

import com.joanna.taskqueue.domain.Job;
import com.joanna.taskqueue.service.JobService;
import com.joanna.taskqueue.web.dto.JobResponse;
import com.joanna.taskqueue.web.dto.SubmitJobRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping
    public ResponseEntity<JobResponse> submit(@Valid @RequestBody SubmitJobRequest request) {
        Job job = jobService.submit(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(JobResponse.from(job));
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobResponse> get(@PathVariable Long id) {
        Job job = jobService.get(id);
        return ResponseEntity.ok(JobResponse.from(job));
    }

    @GetMapping
    public List<JobResponse> list(@RequestParam(defaultValue = "20") int limit) {
        return jobService.listRecent(limit).stream().map(JobResponse::from).toList();
    }
}
