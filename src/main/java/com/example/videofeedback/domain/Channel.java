package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.Instant;

/**
 * A social media channel the pipeline reads comments from. Channels are managed at runtime: they can
 * be added and removed (deactivated) without a restart. A channel is identified by its website
 * (for example "YouTube") and its channel name.
 */
@Entity
@Table(
        name = "channel",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_channel_website_name", columnNames = {"website", "channel_name"}))
public class Channel {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "website", nullable = false, length = 60)
    private String website;

    @Column(name = "channel_name", nullable = false, length = 200)
    private String name;

    @Column(name = "active", nullable = false)
    private boolean active;

    /** Per-channel republish cadence. {@code null} means "use the global default". */
    @Column(name = "publish_interval_seconds")
    private Long publishIntervalSeconds;

    @Enumerated(EnumType.STRING)
    @Column(name = "queue_mode", nullable = false, length = 20)
    private QueueMode queueMode = QueueMode.SHARED;

    @Column(name = "queue_decided_at")
    private Instant queueDecidedAt;

    @Column(name = "queue_decision_reason", length = 1000)
    private String queueDecisionReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Channel() {
    }

    public Channel(String id, String website, String name, Instant now) {
        this.id = id;
        this.website = website;
        this.name = name;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void activate(Instant now) {
        this.active = true;
        this.updatedAt = now;
    }

    public void deactivate(Instant now) {
        this.active = false;
        this.updatedAt = now;
    }

    public String getId() {
        return id;
    }

    public String getWebsite() {
        return website;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public Duration getPublishInterval() {
        return publishIntervalSeconds == null ? null : Duration.ofSeconds(publishIntervalSeconds);
    }

    public void setPublishInterval(Duration interval, Instant now) {
        this.publishIntervalSeconds = interval == null ? null : interval.getSeconds();
        this.updatedAt = now;
    }

    public QueueMode getQueueMode() {
        return queueMode;
    }

    public void setQueueMode(QueueMode mode, String reason, Instant now) {
        this.queueMode = mode == null ? QueueMode.SHARED : mode;
        this.queueDecisionReason = reason;
        this.queueDecidedAt = now;
        this.updatedAt = now;
    }

    public Instant getQueueDecidedAt() {
        return queueDecidedAt;
    }

    public String getQueueDecisionReason() {
        return queueDecisionReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
