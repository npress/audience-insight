package com.example.videofeedback.adapter;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default publisher. It does not call a real platform: it logs the republish and returns a local
 * receipt, which keeps the whole loop runnable end to end. Replace this bean with a YouTube, TikTok
 * or custom adapter in production.
 */
public class LocalVideoPublisher implements VideoPublisher {

    private static final Logger log = LoggerFactory.getLogger(LocalVideoPublisher.class);

    private final Clock clock;

    public LocalVideoPublisher(Clock clock) {
        this.clock = clock;
    }

    @Override
    public PublishReceipt publish(PublishRequest request) {
        String revision = "local-" + request.videoId() + "-v" + request.version() + "-"
                + UUID.randomUUID().toString().substring(0, 8);
        log.info("Republished '{}' ({}) version {} with {} segments; revision {}",
                request.title(), request.platform(), request.version(),
                request.segments().size(), revision);
        return new PublishReceipt(revision, clock.instant());
    }
}
