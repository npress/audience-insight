package com.example.videofeedback.web;

import com.example.videofeedback.service.CommentIngestionService;
import com.example.videofeedback.service.IngestComment;
import com.example.videofeedback.service.IngestResult;
import com.example.videofeedback.service.VideoService;
import com.example.videofeedback.web.dto.ChangeResponse;
import com.example.videofeedback.web.dto.CommentResponse;
import com.example.videofeedback.web.dto.CreateCommentRequest;
import com.example.videofeedback.web.dto.CreateVideoRequest;
import com.example.videofeedback.web.dto.IngestResponse;
import com.example.videofeedback.web.dto.VersionResponse;
import com.example.videofeedback.web.dto.VideoResponse;
import com.example.videofeedback.web.dto.VideoSummaryResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/videos")
public class VideoController {

    private final VideoService videos;
    private final CommentIngestionService ingestion;

    public VideoController(VideoService videos, CommentIngestionService ingestion) {
        this.videos = videos;
        this.ingestion = ingestion;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VideoResponse create(@Valid @RequestBody CreateVideoRequest request) {
        return videos.create(request);
    }

    @GetMapping
    public List<VideoSummaryResponse> list() {
        return videos.list();
    }

    @GetMapping("/{videoId}")
    public VideoResponse get(@PathVariable String videoId) {
        return videos.get(videoId);
    }

    @GetMapping("/{videoId}/versions")
    public List<VersionResponse> versions(@PathVariable String videoId) {
        return videos.versions(videoId);
    }

    @GetMapping("/{videoId}/changes")
    public List<ChangeResponse> changes(@PathVariable String videoId) {
        return videos.changeLog(videoId);
    }

    @GetMapping("/{videoId}/comments")
    public List<CommentResponse> comments(@PathVariable String videoId) {
        return videos.commentLog(videoId);
    }

    /** Webhook-style ingestion used by platform push integrations. Safe to call repeatedly. */
    @PostMapping("/{videoId}/comments")
    public ResponseEntity<IngestResponse> ingest(@PathVariable String videoId,
                                                 @Valid @RequestBody CreateCommentRequest request) {
        IngestResult result = ingestion.ingest(videoId, new IngestComment(request.commentId(),
                request.channelId(), request.author(), request.text(), request.postedAt()));
        HttpStatus status = result == IngestResult.INGESTED ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(new IngestResponse(result.name(), request.commentId()));
    }
}
