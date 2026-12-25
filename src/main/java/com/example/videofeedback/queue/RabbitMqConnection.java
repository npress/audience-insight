package com.example.videofeedback.queue;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import com.rabbitmq.client.MessageProperties;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Small RabbitMQ classic-AMQP gateway. Spring Boot 4's AMQP starter targets AMQP 1.0, which does not
 * expose the classic queue-declaration API this application needs for dynamic per-channel queues.
 * Using the RabbitMQ Java client directly keeps declaration, consumers, and fold-back in one place.
 */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class RabbitMqConnection {

    private static final Logger log = LoggerFactory.getLogger(RabbitMqConnection.class);
    private static final Map<String, Object> DEAD_LETTER_ARGS =
            Map.of("x-dead-letter-exchange", QueueNames.DEAD_LETTER_EXCHANGE);

    private final ConnectionFactory factory;
    private final Object monitor = new Object();
    private Connection connection;
    private Channel channel;
    private boolean sharedTopologyDeclared;

    public RabbitMqConnection(@Value("${spring.rabbitmq.host:localhost}") String host,
                              @Value("${spring.rabbitmq.port:5672}") int port,
                              @Value("${spring.rabbitmq.username:video_feedback}") String username,
                              @Value("${spring.rabbitmq.password:video_feedback}") String password,
                              @Value("${spring.rabbitmq.virtual-host:/}") String virtualHost) {
        this.factory = new ConnectionFactory();
        this.factory.setHost(host);
        this.factory.setPort(port);
        this.factory.setUsername(username);
        this.factory.setPassword(password);
        this.factory.setVirtualHost(virtualHost);
        this.factory.setAutomaticRecoveryEnabled(true);
        this.factory.setNetworkRecoveryInterval(5_000);
        this.factory.setConnectionTimeout(5_000);
    }

    public void ensureSharedTopology() {
        synchronized (monitor) {
            if (sharedTopologyDeclared) {
                return;
            }
            try {
                Channel ch = channel();
                ch.exchangeDeclare(QueueNames.EVALUATION_EXCHANGE, "direct", true);
                ch.exchangeDeclare(QueueNames.ACTION_EXCHANGE, "direct", true);
                ch.exchangeDeclare(QueueNames.DEAD_LETTER_EXCHANGE, "topic", true);
                ch.queueDeclare(QueueNames.DEAD_LETTER_QUEUE, true, false, false, null);
                ch.queueBind(QueueNames.DEAD_LETTER_QUEUE, QueueNames.DEAD_LETTER_EXCHANGE, "#");
                declareQueue(ch, QueueNames.SHARED_EVALUATION,
                        QueueNames.routingKey(CommentStage.EVALUATION, null, false));
                declareQueue(ch, QueueNames.SHARED_ACTION,
                        QueueNames.routingKey(CommentStage.ACTION, null, false));
                sharedTopologyDeclared = true;
            } catch (IOException e) {
                throw new IllegalStateException("Unable to declare shared RabbitMQ topology", e);
            }
        }
    }

    public void ensureDedicatedTopology(String channelId) {
        ensureSharedTopology();
        synchronized (monitor) {
            try {
                Channel ch = channel();
                declareQueue(ch, QueueNames.dedicatedQueue(CommentStage.EVALUATION, channelId),
                        QueueNames.routingKey(CommentStage.EVALUATION, channelId, true));
                declareQueue(ch, QueueNames.dedicatedQueue(CommentStage.ACTION, channelId),
                        QueueNames.routingKey(CommentStage.ACTION, channelId, true));
            } catch (IOException e) {
                throw new IllegalStateException("Unable to declare dedicated RabbitMQ queues for "
                        + channelId, e);
            }
        }
    }

    public void publish(String exchange, String routingKey, String body) {
        synchronized (monitor) {
            try {
                channel().basicPublish(exchange, routingKey, MessageProperties.PERSISTENT_TEXT_PLAIN,
                        body.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException("Unable to publish to " + exchange + "/"
                        + routingKey, e);
            }
        }
    }

    public List<byte[]> drain(String queueName) {
        List<byte[]> messages = new ArrayList<>();
        synchronized (monitor) {
            Channel ch = null;
            try {
                ch = connection().createChannel();
                GetResponse response;
                while ((response = ch.basicGet(queueName, true)) != null) {
                    messages.add(response.getBody());
                }
            } catch (IOException e) {
                log.warn("Unable to drain queue {}: {}", queueName, e.getMessage());
            } finally {
                if (ch != null) {
                    try {
                        ch.close();
                    } catch (IOException | TimeoutException e) {
                        log.debug("Could not close drain channel: {}", e.getMessage());
                    }
                }
            }
        }
        return messages;
    }

    public void deleteQueue(String queueName) {
        synchronized (monitor) {
            try {
                channel().queueDelete(queueName);
            } catch (IOException e) {
                log.warn("Unable to delete queue {}: {}", queueName, e.getMessage());
            }
        }
    }

    public Channel newChannel() {
        synchronized (monitor) {
            try {
                return connection().createChannel();
            } catch (IOException e) {
                throw new IllegalStateException("Unable to open RabbitMQ channel", e);
            }
        }
    }

    private void declareQueue(Channel ch, String queueName, String routingKey) throws IOException {
        ch.queueDeclare(queueName, true, false, false, DEAD_LETTER_ARGS);
        ch.queueBind(queueName, QueueNames.exchange(QueueNames.stageFromQueue(queueName)), routingKey);
    }

    private Channel channel() throws IOException {
        if (connection == null || !connection.isOpen()) {
            connection = null;
            channel = null;
            connection = connect();
        }
        if (channel == null || !channel.isOpen()) {
            channel = connection.createChannel();
        }
        return channel;
    }

    private Connection connection() throws IOException {
        if (connection == null || !connection.isOpen()) {
            connection = connect();
        }
        return connection;
    }

    private Connection connect() throws IOException {
        try {
            return factory.newConnection("video-feedback-queue");
        } catch (TimeoutException e) {
            throw new IOException("Timed out connecting to RabbitMQ", e);
        }
    }

    @PreDestroy
    public void close() {
        synchronized (monitor) {
            try {
                if (channel != null && channel.isOpen()) {
                    channel.close();
                }
            } catch (IOException | TimeoutException ignored) {
                // best effort
            }
            try {
                if (connection != null && connection.isOpen()) {
                    connection.close();
                }
            } catch (IOException ignored) {
                // best effort
            }
        }
    }
}
