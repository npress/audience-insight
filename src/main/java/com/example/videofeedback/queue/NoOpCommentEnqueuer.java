package com.example.videofeedback.queue;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Keeps ingestion usable when the queue pipeline is disabled (for example in MySQL-only tests). */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "false")
public class NoOpCommentEnqueuer implements CommentEnqueuer {

    @Override
    public void enqueue(CommentQueuedMessage message) {
        // Intentionally empty: the direct analysis fallback remains available.
    }
}
