package com.example.videofeedback.queue;

/** Minimal producer contract so ingestion can run with RabbitMQ disabled. */
public interface CommentEnqueuer {

    void enqueue(CommentQueuedMessage message);
}
