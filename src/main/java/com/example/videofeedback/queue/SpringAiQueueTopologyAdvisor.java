package com.example.videofeedback.queue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;

/**
 * Spring AI topology decision. The model receives only aggregate traffic numbers and the current
 * mode, never comment text. If the model fails or returns an unusable answer, the heuristic advisor
 * makes the decision so the scheduler never gets stuck.
 */
public class SpringAiQueueTopologyAdvisor implements QueueTopologyAdvisor {

    private static final Logger log = LoggerFactory.getLogger(SpringAiQueueTopologyAdvisor.class);
    private static final String SYSTEM = """
            You are a RabbitMQ topology controller for a video-comment pipeline.
            A channel starts on shared evaluation and action queues. Dedicated queues isolate one
            noisy channel and reduce head-of-line blocking. Dedicate a channel only when its comment
            traffic is sustained and high enough to justify another pair of queues. Fold a dedicated
            channel back when traffic drops. Preserve hysteresis: do not flip modes on small changes.
            Return JSON with exactly: dedicated (boolean), confidence (0..1), rationale (short string).
            """;

    private final ChatClient chatClient;
    private final QueueTopologyAdvisor fallback;

    public SpringAiQueueTopologyAdvisor(ChatClient chatClient, QueueTopologyAdvisor fallback) {
        this.chatClient = chatClient;
        this.fallback = fallback;
    }

    @Override
    public QueueDecision decide(ChannelTraffic traffic, boolean currentlyDedicated) {
        String user = """
                Channel id: %s
                Currently dedicated: %s
                Comments in the traffic window: %d
                Comments in the last hour: %d
                Total samples retained: %d
                """.formatted(traffic.channelId(), currentlyDedicated, traffic.commentsInWindow(),
                traffic.commentsLastHour(), traffic.totalObserved());
        try {
            QueueDecision decision = chatClient.prompt()
                    .system(SYSTEM)
                    .user(user)
                    .call()
                    .entity(QueueDecision.class);
            if (decision == null) {
                return fallback.decide(traffic, currentlyDedicated);
            }
            return new QueueDecision(decision.dedicated(),
                    Math.max(0.0, Math.min(1.0, decision.confidence())),
                    decision.rationale() == null ? "AI topology decision" : decision.rationale());
        } catch (RuntimeException e) {
            log.warn("Queue topology AI failed for channel {}; using heuristic: {}",
                    traffic.channelId(), e.getMessage());
            return fallback.decide(traffic, currentlyDedicated);
        }
    }
}
