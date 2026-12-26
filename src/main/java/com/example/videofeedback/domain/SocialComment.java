package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * A comment pulled from a social platform. The (platform, commentId) pair is unique, which is the
 * first layer of de-duplication: a comment is never ingested twice.
 */
@Entity
@Table(
        name = "social_comment",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_platform_comment_id", columnNames = {"platform", "comment_id"}))
public class SocialComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "comment_id", nullable = false, length = 200)
    private String commentId;

    @Column(name = "platform", nullable = false, length = 60)
    private String platform;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private Video video;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id")
    private Channel channel;

    @Column(name = "author", length = 200)
    private String author;

    @Column(name = "body", nullable = false, length = 8000)
    private String text;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "analysis_status", nullable = false, length = 20)
    private CommentAnalysisStatus analysisStatus = CommentAnalysisStatus.PENDING;

    @Column(name = "outcome", length = 40)
    private String outcome;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    @Column(name = "analyzed_at_version")
    private int analyzedAtVersion;

    protected SocialComment() {
    }

    public SocialComment(String commentId, String platform, Video video, String author, String text,
                         Instant postedAt, Instant ingestedAt) {
        this.commentId = commentId;
        this.platform = platform;
        this.video = video;
        this.author = author;
        this.text = text;
        this.postedAt = postedAt;
        this.ingestedAt = ingestedAt;
        this.analysisStatus = CommentAnalysisStatus.PENDING;
    }

    public void markAnalyzed(ChangeStatus outcome, int videoVersion, Instant when) {
        this.analysisStatus = CommentAnalysisStatus.ANALYZED;
        this.outcome = outcome.name();
        this.analyzedAtVersion = videoVersion;
        this.analyzedAt = when;
    }

    /** Put the comment back in the queue, e.g. after a staged change went stale. */
    public void reopen(ChangeStatus reason, Instant when) {
        this.analysisStatus = CommentAnalysisStatus.PENDING;
        this.outcome = reason.name();
        this.analyzedAt = when;
    }

    /** Mark a comment that passed the cheap and semantic filters and is ready for the action queue. */
    public void markActionable(Instant when) {
        this.analysisStatus = CommentAnalysisStatus.ACTIONABLE;
        this.outcome = "ACTIONABLE";
        this.analyzedAt = when;
    }

    /** Mark a comment rejected before the action queue, preserving the filter reason for audit. */
    public void markFiltered(String outcome, Instant when) {
        this.analysisStatus = CommentAnalysisStatus.FILTERED;
        this.outcome = outcome;
        this.analyzedAt = when;
    }

    public Long getId() {
        return id;
    }

    public String getCommentId() {
        return commentId;
    }

    public String getPlatform() {
        return platform;
    }

    public Video getVideo() {
        return video;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public String getAuthor() {
        return author;
    }

    public String getText() {
        return text;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }

    public CommentAnalysisStatus getAnalysisStatus() {
        return analysisStatus;
    }

    public String getOutcome() {
        return outcome;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public int getAnalyzedAtVersion() {
        return analyzedAtVersion;
    }
}
