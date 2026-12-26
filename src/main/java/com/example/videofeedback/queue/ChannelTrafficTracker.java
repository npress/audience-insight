package com.example.videofeedback.queue;

import com.example.videofeedback.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory sliding-window traffic counter. It is intentionally cheap: one timestamp per ingested
 * comment, trimmed to the configured window. The durable channel mode is stored on {@code Channel}.
 */
@Component
public class ChannelTrafficTracker {

    private static final int MAX_SAMPLES_PER_CHANNEL = 10_000;

    private final Map<String, Deque<Instant>> samples = new ConcurrentHashMap<>();
    private final Clock clock;
    private final AppProperties properties;

    public ChannelTrafficTracker(Clock clock, AppProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public void record(String channelId) {
        if (channelId == null || channelId.isBlank()) {
            return;
        }
        Deque<Instant> channelSamples = samples.computeIfAbsent(channelId,
                ignored -> new ArrayDeque<>());
        synchronized (channelSamples) {
            channelSamples.addLast(clock.instant());
            trim(channelSamples, clock.instant().minus(Duration.ofHours(1)));
            while (channelSamples.size() > MAX_SAMPLES_PER_CHANNEL) {
                channelSamples.removeFirst();
            }
        }
    }

    public ChannelTraffic snapshot(String channelId) {
        Instant now = clock.instant();
        Deque<Instant> channelSamples = samples.get(channelId);
        if (channelSamples == null) {
            return ChannelTraffic.empty(channelId, now);
        }
        Instant windowStart = now.minus(properties.getQueues().getTrafficWindow());
        Instant hourStart = now.minus(Duration.ofHours(1));
        int inWindow = 0;
        int lastHour = 0;
        synchronized (channelSamples) {
            trim(channelSamples, hourStart);
            for (Instant sample : channelSamples) {
                if (!sample.isBefore(windowStart)) {
                    inWindow++;
                }
                if (!sample.isBefore(hourStart)) {
                    lastHour++;
                }
            }
            return new ChannelTraffic(channelId, inWindow, lastHour, channelSamples.size(),
                    windowStart);
        }
    }

    private static void trim(Deque<Instant> channelSamples, Instant cutoff) {
        while (!channelSamples.isEmpty() && channelSamples.peekFirst().isBefore(cutoff)) {
            channelSamples.removeFirst();
        }
    }
}
