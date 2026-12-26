package com.example.videofeedback.queue;

import java.time.Instant;

/** A traffic snapshot used by the queue topology advisor. */
public record ChannelTraffic(String channelId, int commentsInWindow, int commentsLastHour,
                             int totalObserved, Instant windowStart) {

    public static ChannelTraffic empty(String channelId, Instant now) {
        return new ChannelTraffic(channelId, 0, 0, 0, now);
    }
}
