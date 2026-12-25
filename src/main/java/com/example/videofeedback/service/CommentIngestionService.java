package com.example.videofeedback.service;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.queue.CommentEnqueuer;
import com.example.videofeedback.queue.CommentQueuedMessage;
import com.example.videofeedback.queue.CommentStage;
import com.example.videofeedback.queue.ChannelTrafficTracker;
import com.example.videofeedback.repository.ChannelRepository;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Stores comments pulled from a channel. The unique (platform, commentId) constraint is the first
 * de-duplication gate: the same comment is never stored, and therefore never re-reviewed.
 */
@Service
public class CommentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(CommentIngestionService.class);

    private final VideoRepository videos;
    private final SocialCommentRepository comments;
    private final ChannelRepository channels;
    private final CommentEnqueuer enqueuer;
    private final ChannelTrafficTracker traffic;
    private final Clock clock;

    public CommentIngestionService(VideoRepository videos, SocialCommentRepository comments,
                                   ChannelRepository channels, CommentEnqueuer enqueuer,
                                   ChannelTrafficTracker traffic, Clock clock) {
        this.videos = videos;
        this.comments = comments;
        this.channels = channels;
        this.enqueuer = enqueuer;
        this.traffic = traffic;
        this.clock = clock;
    }

    @Transactional
    public IngestResult ingest(String videoId, IngestComment incoming) {
        Video video = videos.findDetailById(videoId)
                .orElseThrow(() -> new NotFoundException("Video " + videoId + " not found"));
        String commentId = Validation.requireText(incoming.commentId(), "commentId", 200);
        String text = Validation.requireText(incoming.text(), "text", 8000);
        Channel channel = resolveChannel(incoming.channelId(), video);
        String platform = channel != null
                ? channel.getWebsite()
                : Validation.requireText(video.getPlatform(), "platform", 60);

        if (comments.existsByPlatformAndCommentId(platform, commentId)) {
            return IngestResult.ALREADY_KNOWN;
        }
        SocialComment comment = new SocialComment(commentId, platform, video, incoming.author(),
                text, incoming.postedAt(), clock.instant());
        comment.setChannel(channel);
        try {
            comments.save(comment);
        } catch (DataIntegrityViolationException race) {
            return IngestResult.ALREADY_KNOWN;
        }
        traffic.record(channel == null ? null : channel.getId());
        CommentQueuedMessage queued = CommentQueuedMessage.from(comment, CommentStage.EVALUATION);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        enqueuer.enqueue(queued);
                    } catch (RuntimeException e) {
                        log.error("Comment {} was stored but could not be queued: {}",
                                queued.commentId(), e.getMessage());
                    }
                }
            });
        } else {
            enqueuer.enqueue(queued);
        }
        return IngestResult.INGESTED;
    }

    private Channel resolveChannel(String channelId, Video video) {
        if (channelId != null && !channelId.isBlank()) {
            Channel channel = channels.findById(channelId)
                    .orElseThrow(() -> new NotFoundException("Channel " + channelId + " not found"));
            if (!channel.isActive()) {
                throw new IllegalArgumentException("Channel " + channelId + " is not active");
            }
            return channel;
        }
        Channel inherited = video.getChannel();
        if (inherited != null && !inherited.isActive()) {
            throw new IllegalArgumentException("The video's channel is not active");
        }
        return inherited;
    }
}
