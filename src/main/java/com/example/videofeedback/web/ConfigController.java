package com.example.videofeedback.web;

import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.service.DurationParser;
import com.example.videofeedback.service.IntervalJobManager;
import com.example.videofeedback.web.dto.ConfigResponse;
import com.example.videofeedback.web.dto.UpdateIntervalRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Runtime configuration. Interval changes take effect immediately and are persisted. */
@RestController
@RequestMapping("/api/config")
public class ConfigController {

    private final IntervalJobManager jobs;
    private final ReviewAiService reviewAi;

    public ConfigController(IntervalJobManager jobs, ReviewAiService reviewAi) {
        this.jobs = jobs;
        this.reviewAi = reviewAi;
    }

    @GetMapping
    public ConfigResponse current() {
        return snapshot();
    }

    @PutMapping("/publish-interval")
    public ConfigResponse updatePublishInterval(@Valid @RequestBody UpdateIntervalRequest request) {
        jobs.updatePublishInterval(DurationParser.parse(request.interval()));
        return snapshot();
    }

    @PutMapping("/analysis-interval")
    public ConfigResponse updateAnalysisInterval(@Valid @RequestBody UpdateIntervalRequest request) {
        jobs.updateAnalysisInterval(DurationParser.parse(request.interval()));
        return snapshot();
    }

    private ConfigResponse snapshot() {
        return new ConfigResponse(reviewAi.providerName(), jobs.analysisEnabled(),
                jobs.analysisInterval(), jobs.analysisLastRunAt(), jobs.publishEnabled(),
                jobs.publishInterval(), jobs.publishTickInterval(), jobs.publishLastRunAt());
    }
}
