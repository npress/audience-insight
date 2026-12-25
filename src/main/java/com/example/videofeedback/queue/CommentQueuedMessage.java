package com.example.videofeedback.queue;

import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import java.time.Instant;
import java.util.UUID;

/**
 * Self-contained queue envelope. It carries the credential-free {@link AccountKey} and the database
 * keys needed to rehydrate the comment, so a message can move between a shared queue and a channel
 * queue (or back) without consulting a local routing cache.
 */
public record CommentQueuedMessage(
        String messageId,
        CommentStage stage,
        String channelId,
        String channelWebsite,
        String channelName,
        String videoId,
        String videoExternalId,
        Long commentDatabaseId,
        String commentId,
        String author,
        String text,
        Instant postedAt,
        Instant ingestedAt,
        AccountKey accountKey) {

    public static CommentQueuedMessage from(SocialComment comment, CommentStage stage) {
        Video video = comment.getVideo();
        Channel channel = comment.getChannel();
        return new CommentQueuedMessage(
                UUID.randomUUID().toString(),
                stage,
                channel == null ? null : channel.getId(),
                channel == null ? comment.getPlatform() : channel.getWebsite(),
                channel == null ? null : channel.getName(),
                video.getId(),
                video.getExternalId(),
                comment.getId(),
                comment.getCommentId(),
                comment.getAuthor(),
                comment.getText(),
                comment.getPostedAt(),
                comment.getIngestedAt(),
                AccountKey.from(channel, comment.getPlatform()));
    }

    /** Compatibility constructor for messages created before account keys were added. */
    public CommentQueuedMessage(String messageId, CommentStage stage, String channelId,
                                String channelWebsite, String channelName, String videoId,
                                String videoExternalId, Long commentDatabaseId, String commentId,
                                String author, String text, Instant postedAt, Instant ingestedAt) {
        this(messageId, stage, channelId, channelWebsite, channelName, videoId, videoExternalId,
                commentDatabaseId, commentId, author, text, postedAt, ingestedAt,
                AccountKey.from(channelId, channelWebsite));
    }

    public CommentQueuedMessage withStage(CommentStage newStage) {
        return new CommentQueuedMessage(messageId, newStage, channelId, channelWebsite, channelName,
                videoId, videoExternalId, commentDatabaseId, commentId, author, text, postedAt,
                ingestedAt, accountKey);
    }
}
