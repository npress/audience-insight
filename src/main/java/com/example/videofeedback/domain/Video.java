package com.example.videofeedback.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A published video, represented by an ordered script. The script is the editable source of truth
 * that the AI corrects and the publisher pushes to the platform.
 */
@Entity
@Table(name = "video")
public class Video {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "platform", nullable = false, length = 60)
    private String platform;

    @Column(name = "external_id", length = 200)
    private String externalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id")
    private Channel channel;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "last_published_at")
    private Instant lastPublishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version")
    private Long rowVersion;

    @OneToMany(mappedBy = "video", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<VideoSegment> segments = new ArrayList<>();

    protected Video() {
    }

    public Video(String id, String title, String platform, String externalId, Instant now) {
        this.id = id;
        this.title = title;
        this.platform = platform;
        this.externalId = externalId;
        this.currentVersion = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void addSegment(VideoSegment segment) {
        segment.attachTo(this);
        this.segments.add(segment);
    }

    public Optional<VideoSegment> findSegment(String segmentKey) {
        if (segmentKey == null) {
            return Optional.empty();
        }
        String key = segmentKey.trim();
        return segments.stream()
                .filter(s -> s.getSegmentKey().equalsIgnoreCase(key))
                .findFirst();
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getPlatform() {
        return platform;
    }

    public String getExternalId() {
        return externalId;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(int currentVersion) {
        this.currentVersion = currentVersion;
    }

    public Instant getLastPublishedAt() {
        return lastPublishedAt;
    }

    public void setLastPublishedAt(Instant lastPublishedAt) {
        this.lastPublishedAt = lastPublishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<VideoSegment> getSegments() {
        return segments;
    }
}
