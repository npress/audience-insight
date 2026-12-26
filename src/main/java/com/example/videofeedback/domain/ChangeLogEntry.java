package com.example.videofeedback.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Audit trail of every correction decision, from triage to publication. The change hash is the
 * second layer of de-duplication: the same correction proposed by several comments is only applied
 * once.
 */
@Entity
@Table(
        name = "change_log",
        indexes = {
                @Index(name = "idx_change_hash", columnList = "change_hash"),
                @Index(name = "idx_change_video_status", columnList = "video_id,status")
        })
public class ChangeLogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private Video video;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "comment_pk")
    private SocialComment comment;

    @Column(name = "comment_external_id", length = 200)
    private String commentExternalId;

    @Column(name = "change_hash", length = 64)
    private String changeHash;

    @Column(name = "segment_key", length = 120)
    private String segmentKey;

    @Lob
    @Column(name = "previous_narration", length = 16_777_215)
    private String previousNarration;

    @Lob
    @Column(name = "proposed_narration", length = 16_777_215)
    private String proposedNarration;

    @Column(name = "issue_summary", length = 1000)
    private String issueSummary;

    @Column(name = "rationale", length = 2000)
    private String rationale;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private ChangeStatus status;

    @Column(name = "triage_confidence", nullable = false)
    private double triageConfidence;

    @Column(name = "accuracy_confidence", nullable = false)
    private double accuracyConfidence;

    @Column(name = "from_version")
    private Integer fromVersion;

    @Column(name = "to_version")
    private Integer toVersion;

    @Column(name = "run_id", length = 36)
    private String runId;

    @Column(name = "duplicate_of_id")
    private Long duplicateOfId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "applied_at")
    private Instant appliedAt;

    protected ChangeLogEntry() {
    }

    public static ChangeLogEntry rejected(Video video, SocialComment comment, String runId,
                                          ChangeStatus status, String rationale,
                                          double triageConfidence, Instant now) {
        ChangeLogEntry entry = new ChangeLogEntry();
        entry.video = video;
        entry.comment = comment;
        entry.commentExternalId = comment != null ? comment.getCommentId() : null;
        entry.runId = runId;
        entry.status = status;
        entry.rationale = truncate(rationale, 2000);
        entry.triageConfidence = triageConfidence;
        entry.createdAt = now;
        return entry;
    }

    public static ChangeLogEntry staged(Video video, SocialComment comment, String runId,
                                        String changeHash, CorrectionData correction,
                                        double triageConfidence, double accuracyConfidence,
                                        Instant now) {
        ChangeLogEntry entry = new ChangeLogEntry();
        entry.video = video;
        entry.comment = comment;
        entry.commentExternalId = comment != null ? comment.getCommentId() : null;
        entry.runId = runId;
        entry.changeHash = changeHash;
        entry.segmentKey = correction.segmentKey();
        entry.previousNarration = correction.previousNarration();
        entry.proposedNarration = correction.proposedNarration();
        entry.issueSummary = truncate(correction.issueSummary(), 1000);
        entry.rationale = truncate(correction.justification(), 2000);
        entry.status = ChangeStatus.STAGED;
        entry.triageConfidence = triageConfidence;
        entry.accuracyConfidence = accuracyConfidence;
        entry.createdAt = now;
        return entry;
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max - 1) + "…";
    }

    /** Small carrier so the entity factory does not need a long parameter list. */
    public record CorrectionData(String segmentKey, String previousNarration, String proposedNarration,
                                 String issueSummary, String justification) {
    }

    public Long getId() {
        return id;
    }

    public Video getVideo() {
        return video;
    }

    public SocialComment getComment() {
        return comment;
    }

    public String getCommentExternalId() {
        return commentExternalId;
    }

    public String getChangeHash() {
        return changeHash;
    }

    public void setChangeHash(String changeHash) {
        this.changeHash = changeHash;
    }

    public String getSegmentKey() {
        return segmentKey;
    }

    public void setSegmentKey(String segmentKey) {
        this.segmentKey = segmentKey;
    }

    public String getPreviousNarration() {
        return previousNarration;
    }

    public String getProposedNarration() {
        return proposedNarration;
    }

    public String getIssueSummary() {
        return issueSummary;
    }

    public String getRationale() {
        return rationale;
    }

    public ChangeStatus getStatus() {
        return status;
    }

    public void setStatus(ChangeStatus status) {
        this.status = status;
    }

    public double getTriageConfidence() {
        return triageConfidence;
    }

    public double getAccuracyConfidence() {
        return accuracyConfidence;
    }

    public void setAccuracyConfidence(double accuracyConfidence) {
        this.accuracyConfidence = accuracyConfidence;
    }

    public Integer getFromVersion() {
        return fromVersion;
    }

    public void setFromVersion(Integer fromVersion) {
        this.fromVersion = fromVersion;
    }

    public Integer getToVersion() {
        return toVersion;
    }

    public void setToVersion(Integer toVersion) {
        this.toVersion = toVersion;
    }

    public String getRunId() {
        return runId;
    }

    public Long getDuplicateOfId() {
        return duplicateOfId;
    }

    public void setDuplicateOfId(Long duplicateOfId) {
        this.duplicateOfId = duplicateOfId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }

    public void setAppliedAt(Instant appliedAt) {
        this.appliedAt = appliedAt;
    }

    public void setRationale(String rationale) {
        this.rationale = truncate(rationale, 2000);
    }
}
