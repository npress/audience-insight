package com.example.videofeedback.web;

import com.example.videofeedback.service.AnalysisReport;
import com.example.videofeedback.service.CommentAnalysisService;
import com.example.videofeedback.service.CommentPollingService;
import com.example.videofeedback.service.PollReport;
import com.example.videofeedback.service.PublishReport;
import com.example.videofeedback.service.PublishService;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Manual triggers for the same work the scheduler performs, useful for operations and tests. */
@RestController
@RequestMapping("/api")
public class PipelineController {

    private final CommentAnalysisService analysis;
    private final PublishService publish;
    private final CommentPollingService polling;

    public PipelineController(CommentAnalysisService analysis, PublishService publish,
                              CommentPollingService polling) {
        this.analysis = analysis;
        this.publish = publish;
        this.polling = polling;
    }

    @PostMapping("/pipeline/poll")
    public PollReport poll() {
        return polling.pollActiveChannels();
    }

    @PostMapping("/pipeline/analyze")
    public List<AnalysisReport> analyzeAll() {
        return analysis.analyzeAllVideos();
    }

    @PostMapping("/pipeline/publish")
    public List<PublishReport> publishAll() {
        return publish.publishDue();
    }

    @PostMapping("/videos/{videoId}/analyze")
    public AnalysisReport analyze(@PathVariable String videoId) {
        return analysis.analyzeVideo(videoId);
    }

    @PostMapping("/videos/{videoId}/publish")
    public PublishReport publish(@PathVariable String videoId) {
        return publish.publishVideo(videoId);
    }
}
