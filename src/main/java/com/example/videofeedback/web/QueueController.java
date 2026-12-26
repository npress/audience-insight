package com.example.videofeedback.web;

import com.example.videofeedback.queue.QueueTopologyManager;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Operational view of queue routing and manual overrides for the traffic advisor. */
@RestController
@RequestMapping("/api/queues")
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class QueueController {

    private final QueueTopologyManager topology;

    public QueueController(QueueTopologyManager topology) {
        this.topology = topology;
    }

    @GetMapping
    public List<QueueTopologyManager.QueueStatus> statuses() {
        return topology.statuses();
    }

    @PostMapping("/evaluate")
    public QueueTopologyManager.QueueEvaluationReport evaluateAll() {
        return topology.evaluateAll();
    }

    @PostMapping("/channels/{channelId}/evaluate")
    public QueueTopologyManager.QueueStatus evaluate(@PathVariable String channelId) {
        return topology.evaluateChannel(channelId);
    }

    @PostMapping("/channels/{channelId}/dedicated")
    public QueueTopologyManager.QueueStatus promote(@PathVariable String channelId,
                                                    @RequestParam(required = false) String reason) {
        return topology.promote(channelId, reason);
    }

    @DeleteMapping("/channels/{channelId}/dedicated")
    public QueueTopologyManager.QueueStatus foldBack(@PathVariable String channelId,
                                                     @RequestParam(required = false) String reason) {
        return topology.foldBack(channelId, reason);
    }
}
