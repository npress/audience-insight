package com.example.videofeedback.service;

import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.repository.ChannelRepository;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.repository.VideoVersionRepository;
import com.example.videofeedback.web.dto.ChangeResponse;
import com.example.videofeedback.web.dto.CommentResponse;
import com.example.videofeedback.web.dto.CreateVideoRequest;
import com.example.videofeedback.web.dto.SegmentRequest;
import com.example.videofeedback.web.dto.SegmentResponse;
import com.example.videofeedback.web.dto.VersionResponse;
import com.example.videofeedback.web.dto.VideoResponse;
import com.example.videofeedback.web.dto.VideoSummaryResponse;
import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VideoService {

    private final VideoRepository videos;
    private final VideoVersionRepository versions;
    private final ChangeLogRepository changes;
    private final SocialCommentRepository comments;
    private final ChannelRepository channels;
    private final Clock clock;

    public VideoService(VideoRepository videos, VideoVersionRepository versions,
                        ChangeLogRepository changes, SocialCommentRepository comments,
                        ChannelRepository channels, Clock clock) {
        this.videos = videos;
        this.versions = versions;
        this.changes = changes;
        this.comments = comments;
        this.channels = channels;
        this.clock = clock;
    }

    @Transactional
    public VideoResponse create(CreateVideoRequest request) {
        String title = Validation.requireText(request.title(), "title", 300);
        Channel channel = null;
        if (request.channelId() != null && !request.channelId().isBlank()) {
            channel = channels.findById(request.channelId())
                    .orElseThrow(() -> new NotFoundException("Channel " + request.channelId() + " not found"));
            if (!channel.isActive()) {
                throw new IllegalArgumentException("Channel " + request.channelId() + " is not active");
            }
        }
        String platform = request.platform() != null && !request.platform().isBlank()
                ? Validation.requireText(request.platform(), "platform", 60)
                : (channel != null ? channel.getWebsite() : "unknown");

        Video video = new Video(UUID.randomUUID().toString(), title, platform,
                blankToNull(request.externalId()), clock.instant());
        video.setChannel(channel);

        Set<String> keys = new HashSet<>();
        int position = 0;
        for (SegmentRequest segment : request.segments()) {
            String key = Validation.requireText(segment.segmentKey(), "segmentKey", 120);
            if (!keys.add(key.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate segmentKey: " + key);
            }
            String narration = Validation.requireText(segment.narration(), "narration", 20000);
            video.addSegment(new VideoSegment(key, position++, blankToNull(segment.heading()), narration));
        }
        videos.save(video);
        return detail(video);
    }

    @Transactional(readOnly = true)
    public VideoResponse get(String videoId) {
        return detail(requireVideo(videoId));
    }

    @Transactional(readOnly = true)
    public List<VideoSummaryResponse> list() {
        return videos.findAllDetailed().stream().map(video -> {
            Channel channel = video.getChannel();
            return new VideoSummaryResponse(video.getId(), video.getTitle(), video.getPlatform(),
                    video.getExternalId(), channel == null ? null : channel.getId(),
                    video.getCurrentVersion(), video.getLastPublishedAt(), video.getSegments().size());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<VersionResponse> versions(String videoId) {
        requireVideo(videoId);
        return versions.findForVideo(videoId).stream()
                .map(version -> new VersionResponse(version.getVersionNumber(), version.getPublishedAt(),
                        version.getSummary(), version.getAppliedChangeCount(), version.getPublisherReceipt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChangeResponse> changeLog(String videoId) {
        requireVideo(videoId);
        return changes.findForVideo(videoId).stream()
                .map(entry -> new ChangeResponse(entry.getId(), entry.getCommentExternalId(),
                        entry.getSegmentKey(), entry.getStatus().name(), entry.getIssueSummary(),
                        entry.getRationale(), entry.getTriageConfidence(), entry.getAccuracyConfidence(),
                        entry.getFromVersion(), entry.getToVersion(), entry.getDuplicateOfId(),
                        entry.getRunId(), entry.getCreatedAt(), entry.getAppliedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CommentResponse> commentLog(String videoId) {
        requireVideo(videoId);
        return comments.findForVideo(videoId).stream()
                .map(comment -> new CommentResponse(comment.getId(), comment.getCommentId(),
                        comment.getPlatform(), channelId(comment), comment.getAuthor(), comment.getText(),
                        comment.getAnalysisStatus().name(), comment.getOutcome(),
                        comment.getAnalyzedAtVersion(), comment.getPostedAt(), comment.getIngestedAt(),
                        comment.getAnalyzedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Video requireVideo(String videoId) {
        return videos.findDetailById(videoId)
                .orElseThrow(() -> new NotFoundException("Video " + videoId + " not found"));
    }

    private VideoResponse detail(Video video) {
        Channel channel = video.getChannel();
        List<SegmentResponse> segments = video.getSegments().stream()
                .sorted(Comparator.comparingInt(VideoSegment::getPosition))
                .map(segment -> new SegmentResponse(segment.getSegmentKey(), segment.getPosition(),
                        segment.getHeading(), segment.getNarration()))
                .toList();
        return new VideoResponse(video.getId(), video.getTitle(), video.getPlatform(),
                video.getExternalId(), channel == null ? null : channel.getId(),
                channel == null ? null : channel.getWebsite(), channel == null ? null : channel.getName(),
                video.getCurrentVersion(), video.getLastPublishedAt(), video.getCreatedAt(),
                video.getUpdatedAt(), segments);
    }

    private static String channelId(SocialComment comment) {
        return comment.getChannel() == null ? null : comment.getChannel().getId();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
