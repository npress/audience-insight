package com.example.videofeedback.queue;

import com.example.videofeedback.config.AppProperties;

/** Offline fallback with hysteresis: promote above one threshold, demote only below a lower one. */
public class HeuristicQueueTopologyAdvisor implements QueueTopologyAdvisor {

    private final AppProperties properties;

    public HeuristicQueueTopologyAdvisor(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public QueueDecision decide(ChannelTraffic traffic, boolean currentlyDedicated) {
        int promote = properties.getQueues().getPromoteThreshold();
        int demote = properties.getQueues().getDemoteThreshold();
        if (currentlyDedicated) {
            if (traffic.commentsInWindow() <= demote) {
                return new QueueDecision(false, 0.75,
                        "Traffic fell to " + traffic.commentsInWindow()
                                + " comments in the window; fold back to the shared queues.");
            }
            return new QueueDecision(true, 0.6,
                    "Traffic is still above the demote threshold; keep dedicated queues.");
        }
        if (traffic.commentsInWindow() >= promote) {
            return new QueueDecision(true, 0.85,
                    "Traffic reached " + traffic.commentsInWindow()
                            + " comments in the window; give this channel dedicated queues.");
        }
        return QueueDecision.keepShared("Traffic is below the promote threshold; keep shared queues.");
    }
}
