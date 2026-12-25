package com.example.videofeedback.domain;

/** Where a channel's comment messages are routed. */
public enum QueueMode {
    /** Shared evaluation/action queues. */
    SHARED,
    /** Dedicated evaluation/action queues for this channel. */
    DEDICATED
}
