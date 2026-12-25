package com.example.videofeedback.web.dto;

import java.time.Instant;

public record ChangeResponse(Long id, String commentId, String segmentKey, String status,
                             String issueSummary, String rationale, double triageConfidence,
                             double accuracyConfidence, Integer fromVersion, Integer toVersion,
                             Long duplicateOfId, String runId, Instant createdAt, Instant appliedAt) {
}
