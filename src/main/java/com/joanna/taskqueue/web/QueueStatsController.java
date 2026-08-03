package com.joanna.taskqueue.web;

import com.joanna.taskqueue.service.QueueStatsService;
import com.joanna.taskqueue.web.dto.QueueStatsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/queue")
public class QueueStatsController {

    private final QueueStatsService queueStatsService;

    public QueueStatsController(QueueStatsService queueStatsService) {
        this.queueStatsService = queueStatsService;
    }

    @GetMapping("/stats")
    public QueueStatsResponse stats() {
        return queueStatsService.getStats();
    }
}
