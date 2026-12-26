package com.example.videofeedback.web.dto;

import com.example.videofeedback.domain.Channel;
import java.time.Duration;
import java.time.Instant;

/**
 * Channel view. {@code publishInterval} is the effective cadence and {@code publishIntervalSource}
 * is {@code CHANNEL} when it is a per-channel override or {@code GLOBAL} when it inherits the
 * application default. {@code notice} is populated on changes to tell the caller where the cadence
 * can be adjusted.
 */
public record ChannelResponse(String id, String website, String name, boolean active,
                              Duration publishInterval, String publishIntervalSource,
                              String queueMode, String queueDecisionReason,
                              String notice, Instant createdAt, Instant updatedAt) {

    public static ChannelResponse from(Channel channel, Duration effectiveInterval, String notice) {
        String source = channel.getPublishInterval() == null ? "GLOBAL" : "CHANNEL";
        return new ChannelResponse(channel.getId(), channel.getWebsite(), channel.getName(),
                channel.isActive(), effectiveInterval, source, channel.getQueueMode().name(),
                channel.getQueueDecisionReason(), notice, channel.getCreatedAt(),
                channel.getUpdatedAt());
    }
}
