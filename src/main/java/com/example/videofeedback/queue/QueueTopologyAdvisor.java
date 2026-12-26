package com.example.videofeedback.queue;

/** Decides whether a channel's traffic warrants dedicated queues. */
public interface QueueTopologyAdvisor {

    QueueDecision decide(ChannelTraffic traffic, boolean currentlyDedicated);
}
