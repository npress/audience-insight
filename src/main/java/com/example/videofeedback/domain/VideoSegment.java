package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One ordered chunk of a video script (a scene, a code walkthrough, a chapter, ...). */
@Entity
@Table(
        name = "video_segment",
        uniqueConstraints = @UniqueConstraint(name = "uk_video_segment_key", columnNames = {"video_id", "segment_key"}))
public class VideoSegment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private Video video;

    @Column(name = "segment_key", nullable = false, length = 120)
    private String segmentKey;

    @Column(name = "segment_position", nullable = false)
    private int position;

    @Column(name = "heading", length = 200)
    private String heading;

    @Lob
    @Column(name = "narration", nullable = false, length = 16_777_215)
    private String narration;

    protected VideoSegment() {
    }

    public VideoSegment(String segmentKey, int position, String heading, String narration) {
        this.segmentKey = segmentKey;
        this.position = position;
        this.heading = heading;
        this.narration = narration;
    }

    void attachTo(Video video) {
        this.video = video;
    }

    public Long getId() {
        return id;
    }

    public String getSegmentKey() {
        return segmentKey;
    }

    public int getPosition() {
        return position;
    }

    public String getHeading() {
        return heading;
    }

    public String getNarration() {
        return narration;
    }

    public void setNarration(String narration) {
        this.narration = narration;
    }
}
