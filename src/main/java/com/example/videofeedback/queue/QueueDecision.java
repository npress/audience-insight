package com.example.videofeedback.queue;

/** AI/heuristic decision about whether one channel should have dedicated queues. */
public record QueueDecision(boolean dedicated, double confidence, String rationale) {

    public static QueueDecision keepShared(String rationale) {
        return new QueueDecision(false, 0.7, rationale);
    }

    public static QueueDecision dedicate(String rationale) {
        return new QueueDecision(true, 0.8, rationale);
    }
}
