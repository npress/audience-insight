package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/** Immutable record of a successful republish. */
@Entity
@Table(
        name = "video_version",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_video_version_number", columnNames = {"video_id", "version_number"}))
public class VideoVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private Video video;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "summary", length = 1000)
    private String summary;

    @Column(name = "publisher_receipt", length = 300)
    private String publisherReceipt;

    @Column(name = "applied_change_count", nullable = false)
    private int appliedChangeCount;

    protected VideoVersion() {
    }

    public VideoVersion(Video video, int versionNumber, Instant publishedAt, String summary,
                        String publisherReceipt, int appliedChangeCount) {
        this.video = video;
        this.versionNumber = versionNumber;
        this.publishedAt = publishedAt;
        this.summary = summary;
        this.publisherReceipt = publisherReceipt;
        this.appliedChangeCount = appliedChangeCount;
    }

    public Long getId() {
        return id;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public String getSummary() {
        return summary;
    }

    public String getPublisherReceipt() {
        return publisherReceipt;
    }

    public int getAppliedChangeCount() {
        return appliedChangeCount;
    }
}
