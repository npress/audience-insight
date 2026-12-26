package com.example.videofeedback.adapter;

/**
 * Pushes a corrected video to a platform. Implementations should be idempotent on
 * (videoId, version): a retry after a failed database commit must not create a second publish.
 */
public interface VideoPublisher {

    PublishReceipt publish(PublishRequest request);
}
