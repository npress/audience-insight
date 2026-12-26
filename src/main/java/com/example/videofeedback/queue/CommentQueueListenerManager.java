package com.example.videofeedback.queue;

import com.rabbitmq.client.Channel;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Owns one RabbitMQ consumer per active queue. Shared consumers are started at boot; dedicated
 * consumers are added/removed by {@link QueueTopologyManager} when the advisor changes a channel's
 * mode.
 */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class CommentQueueListenerManager {

    private static final Logger log = LoggerFactory.getLogger(CommentQueueListenerManager.class);

    private final RabbitMqConnection rabbit;
    private final CommentQueueConsumer consumer;
    private final Map<String, ConsumerHandle> consumers = new ConcurrentHashMap<>();

    public CommentQueueListenerManager(RabbitMqConnection rabbit, CommentQueueConsumer consumer) {
        this.rabbit = rabbit;
        this.consumer = consumer;
    }

    public void startShared() {
        start(QueueNames.SHARED_EVALUATION, CommentStage.EVALUATION);
        start(QueueNames.SHARED_ACTION, CommentStage.ACTION);
    }

    public void startDedicated(String channelId) {
        start(QueueNames.dedicatedQueue(CommentStage.EVALUATION, channelId),
                CommentStage.EVALUATION);
        start(QueueNames.dedicatedQueue(CommentStage.ACTION, channelId), CommentStage.ACTION);
    }

    public synchronized void start(String queueName, CommentStage stage) {
        if (consumers.containsKey(queueName)) {
            return;
        }
        try {
            Channel channel = rabbit.newChannel();
            channel.basicQos(1);
            String consumerTag = channel.basicConsume(queueName, false,
                    (tag, delivery) -> {
                        try {
                            consumer.onMessage(stage, delivery.getBody());
                            channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
                        } catch (RuntimeException | IOException e) {
                            log.error("Comment message failed on {}: {}", queueName, e.getMessage(), e);
                            try {
                                channel.basicNack(delivery.getEnvelope().getDeliveryTag(), false,
                                        false);
                            } catch (IOException nackFailure) {
                                log.error("Could not reject failed message on {}", queueName,
                                        nackFailure);
                            }
                        }
                    },
                    tag -> log.warn("Consumer cancelled on {}: {}", queueName, tag));
            consumers.put(queueName, new ConsumerHandle(channel, consumerTag));
            log.info("Listening for {} comments on {}", stage, queueName);
        } catch (IOException e) {
            log.error("Could not start listener for {}: {}", queueName, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Could not connect RabbitMQ listener for {}: {}", queueName, e.getMessage());
        }
    }

    public synchronized void stop(String queueName) {
        ConsumerHandle handle = consumers.remove(queueName);
        if (handle == null) {
            return;
        }
        try {
            handle.channel().basicCancel(handle.consumerTag());
        } catch (IOException e) {
            log.warn("Could not cancel consumer on {}: {}", queueName, e.getMessage());
        }
        try {
            handle.channel().close();
        } catch (IOException | java.util.concurrent.TimeoutException e) {
            log.warn("Could not close consumer channel for {}: {}", queueName, e.getMessage());
        }
        log.info("Stopped listener for {}", queueName);
    }

    public void stopDedicated(String channelId) {
        stop(QueueNames.dedicatedQueue(CommentStage.EVALUATION, channelId));
        stop(QueueNames.dedicatedQueue(CommentStage.ACTION, channelId));
    }

    @PreDestroy
    public void stopAll() {
        consumers.keySet().forEach(this::stop);
    }

    private record ConsumerHandle(Channel channel, String consumerTag) {
    }
}

