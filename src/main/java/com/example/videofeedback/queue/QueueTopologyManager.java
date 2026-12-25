package com.example.videofeedback.queue;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.QueueMode;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Owns the dynamic part of the topology. The advisor sees aggregate traffic and decides whether a
 * channel should keep using the shared queues or get a dedicated pair. Promotion declares and
 * starts the queues immediately; folding back drains them into the shared queues first.
 */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class QueueTopologyManager {

    private static final Logger log = LoggerFactory.getLogger(QueueTopologyManager.class);

    private final ChannelRepository channels;
    private final ChannelTrafficTracker traffic;
    private final QueueTopologyAdvisor advisor;
    private final RabbitCommentQueuePublisher publisher;
    private final CommentQueueListenerManager listeners;
    private final Clock clock;

    public QueueTopologyManager(ChannelRepository channels, ChannelTrafficTracker traffic,
                                QueueTopologyAdvisor advisor,
                                RabbitCommentQueuePublisher publisher,
                                CommentQueueListenerManager listeners, Clock clock) {
        this.channels = channels;
        this.traffic = traffic;
        this.advisor = advisor;
        this.publisher = publisher;
        this.listeners = listeners;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        try {
            publisher.ensureSharedTopology();
            listeners.startShared();
        } catch (RuntimeException e) {
            log.error("RabbitMQ is not reachable at startup; queue workers will retry on the next "
                    + "operation: {}", e.getMessage());
        }
        for (Channel channel : channels.findByActiveTrueOrderByWebsiteAscNameAsc()) {
            if (channel.getQueueMode() == QueueMode.DEDICATED) {
                try {
                    publisher.ensureDedicatedQueues(channel.getId());
                    listeners.startDedicated(channel.getId());
                    log.info("Restored dedicated queues for channel {} ({})", channel.getName(),
                            channel.getId());
                } catch (RuntimeException e) {
                    log.error("Could not restore dedicated queues for channel {}: {}",
                            channel.getId(), e.getMessage());
                }
            }
        }
    }

    public QueueEvaluationReport evaluateAll() {
        listeners.startShared();
        List<QueueStatus> statuses = new ArrayList<>();
        int promoted = 0;
        int demoted = 0;
        for (Channel channel : channels.findByActiveTrueOrderByWebsiteAscNameAsc()) {
            if (channel.getQueueMode() == QueueMode.DEDICATED) {
                ensureDedicated(channel.getId());
            }
            ChannelTraffic snapshot = traffic.snapshot(channel.getId());
            QueueDecision decision = advisor.decide(snapshot,
                    channel.getQueueMode() == QueueMode.DEDICATED);
            if (decision.dedicated() && channel.getQueueMode() == QueueMode.SHARED) {
                promote(channel, decision);
                promoted++;
            } else if (!decision.dedicated() && channel.getQueueMode() == QueueMode.DEDICATED) {
                foldBack(channel, decision);
                demoted++;
            }
            statuses.add(status(channel, snapshot, decision));
        }
        return new QueueEvaluationReport(statuses.size(), promoted, demoted, statuses);
    }

    public QueueStatus evaluateChannel(String channelId) {
        Channel channel = getChannel(channelId);
        if (channel.getQueueMode() == QueueMode.DEDICATED) {
            ensureDedicated(channelId);
        }
        ChannelTraffic snapshot = traffic.snapshot(channelId);
        QueueDecision decision = advisor.decide(snapshot,
                channel.getQueueMode() == QueueMode.DEDICATED);
        if (decision.dedicated() && channel.getQueueMode() == QueueMode.SHARED) {
            promote(channel, decision);
        } else if (!decision.dedicated() && channel.getQueueMode() == QueueMode.DEDICATED) {
            foldBack(channel, decision);
        }
        return status(channel, snapshot, decision);
    }

    public QueueStatus promote(String channelId, String reason) {
        Channel channel = getChannel(channelId);
        QueueDecision decision = new QueueDecision(true, 1.0,
                reason == null ? "Manual promotion" : reason);
        promote(channel, decision);
        return status(channel, traffic.snapshot(channelId), decision);
    }

    public QueueStatus foldBack(String channelId, String reason) {
        Channel channel = getChannel(channelId);
        QueueDecision decision = new QueueDecision(false, 1.0,
                reason == null ? "Manual fold-back" : reason);
        foldBack(channel, decision);
        return status(channel, traffic.snapshot(channelId), decision);
    }

    public List<QueueStatus> statuses() {
        return channels.findByActiveTrueOrderByWebsiteAscNameAsc().stream()
                .map(channel -> status(channel, traffic.snapshot(channel.getId()),
                        new QueueDecision(channel.getQueueMode() == QueueMode.DEDICATED, 1.0,
                                channel.getQueueDecisionReason())))
                .toList();
    }

    private void ensureDedicated(String channelId) {
        try {
            publisher.ensureDedicatedQueues(channelId);
            listeners.startDedicated(channelId);
        } catch (RuntimeException e) {
            log.warn("Could not ensure dedicated queues for channel {}: {}", channelId,
                    e.getMessage());
        }
    }

    private void promote(Channel channel, QueueDecision decision) {
        publisher.ensureDedicatedQueues(channel.getId());
        listeners.startDedicated(channel.getId());
        channel.setQueueMode(QueueMode.DEDICATED, decision.rationale(), clock.instant());
        channels.save(channel);
        log.info("Promoted channel {} ({}) to dedicated queues: {}", channel.getName(),
                channel.getId(), decision.rationale());
    }

    private void foldBack(Channel channel, QueueDecision decision) {
        listeners.stopDedicated(channel.getId());
        List<CommentQueuedMessage> drained = new ArrayList<>();
        drained.addAll(publisher.drain(QueueNames.dedicatedQueue(CommentStage.EVALUATION,
                channel.getId())));
        drained.addAll(publisher.drain(QueueNames.dedicatedQueue(CommentStage.ACTION,
                channel.getId())));
        for (CommentQueuedMessage message : drained) {
            publisher.publishToShared(message);
        }
        publisher.deleteDedicatedQueues(channel.getId());
        channel.setQueueMode(QueueMode.SHARED, decision.rationale(), clock.instant());
        channels.save(channel);
        log.info("Folded channel {} ({}) back to shared queues; moved {} message(s): {}",
                channel.getName(), channel.getId(), drained.size(), decision.rationale());
    }

    private QueueStatus status(Channel channel, ChannelTraffic snapshot, QueueDecision decision) {
        boolean dedicated = channel.getQueueMode() == QueueMode.DEDICATED;
        String evaluationQueue = dedicated
                ? QueueNames.dedicatedQueue(CommentStage.EVALUATION, channel.getId())
                : QueueNames.SHARED_EVALUATION;
        String actionQueue = dedicated
                ? QueueNames.dedicatedQueue(CommentStage.ACTION, channel.getId())
                : QueueNames.SHARED_ACTION;
        return new QueueStatus(channel.getId(), channel.getWebsite(), channel.getName(),
                channel.getQueueMode().name(), evaluationQueue, actionQueue,
                snapshot.commentsInWindow(), snapshot.commentsLastHour(),
                decision == null ? null : decision.rationale(), channel.getQueueDecidedAt());
    }

    private Channel getChannel(String channelId) {
        return channels.findById(channelId)
                .orElseThrow(() -> new IllegalArgumentException("Channel " + channelId
                        + " not found"));
    }

    public record QueueStatus(String channelId, String website, String name, String mode,
                              String evaluationQueue, String actionQueue, int commentsInWindow,
                              int commentsLastHour, String decisionReason, Instant decidedAt) {
    }

    public record QueueEvaluationReport(int evaluated, int promoted, int demoted,
                                        List<QueueStatus> channels) {
    }
}
