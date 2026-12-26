package com.example.videofeedback.queue;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.QueueMode;
import com.example.videofeedback.repository.ChannelRepository;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes envelopes to the shared or a channel's dedicated queue. Routing is based on the
 * persisted channel mode, not on in-memory state, so a restart does not send a dedicated channel
 * back to the shared queue.
 */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class RabbitCommentQueuePublisher implements CommentEnqueuer {

    private static final Logger log = LoggerFactory.getLogger(RabbitCommentQueuePublisher.class);

    private final RabbitMqConnection rabbit;
    private final ChannelRepository channels;
    private final JsonMapper mapper = new JsonMapper();

    public RabbitCommentQueuePublisher(RabbitMqConnection rabbit, ChannelRepository channels) {
        this.rabbit = rabbit;
        this.channels = channels;
    }

    @Override
    public void enqueue(CommentQueuedMessage message) {
        Channel channel = message.channelId() == null ? null
                : channels.findById(message.channelId()).orElse(null);
        boolean dedicated = channel != null && channel.getQueueMode() == QueueMode.DEDICATED;
        if (dedicated) {
            ensureDedicatedQueues(channel.getId());
        } else {
            rabbit.ensureSharedTopology();
        }
        send(message, dedicated);
    }

    /** Re-enqueues a message onto the shared queue, preserving its channel identity in the body. */
    public void publishToShared(CommentQueuedMessage message) {
        rabbit.ensureSharedTopology();
        send(message, false);
    }

    public void ensureDedicatedQueues(String channelId) {
        rabbit.ensureDedicatedTopology(channelId);
    }

    public void ensureSharedTopology() {
        rabbit.ensureSharedTopology();
    }

    public void deleteDedicatedQueues(String channelId) {
        rabbit.deleteQueue(QueueNames.dedicatedQueue(CommentStage.EVALUATION, channelId));
        rabbit.deleteQueue(QueueNames.dedicatedQueue(CommentStage.ACTION, channelId));
    }

    /** Drains a dedicated queue and returns its decoded messages. */
    public List<CommentQueuedMessage> drain(String queueName) {
        List<CommentQueuedMessage> drained = new ArrayList<>();
        for (byte[] body : rabbit.drain(queueName)) {
            try {
                drained.add(mapper.readValue(new String(body, StandardCharsets.UTF_8),
                        CommentQueuedMessage.class));
            } catch (RuntimeException e) {
                log.warn("Discarding unreadable message from queue {}: {}", queueName,
                        e.getMessage());
            }
        }
        return drained;
    }

    private void send(CommentQueuedMessage message, boolean dedicated) {
        String exchange = QueueNames.exchange(message.stage());
        String routingKey = QueueNames.routingKey(message.stage(), message.channelId(), dedicated);
        try {
            rabbit.publish(exchange, routingKey, mapper.writeValueAsString(message));
        } catch (RuntimeException e) {
            throw new IllegalStateException("Unable to publish comment " + message.commentId()
                    + " to " + exchange + "/" + routingKey, e);
        }
    }
}

