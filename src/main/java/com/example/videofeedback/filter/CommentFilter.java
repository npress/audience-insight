package com.example.videofeedback.filter;

import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.ChangeStatus;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.TriageType;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.service.ChangeFingerprint;
import com.example.videofeedback.service.VideoContextFactory;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Evaluates whether a comment is worth putting on the action queue. A comment passes only when it
 * makes a technical claim and the proposed correction differs from the currently published script
 * and from every change already recorded in the change log. Accuracy remains the responsibility of
 * the action consumer, so a technically wrong but concrete critique is still fact-checked before it
 * can be staged.
 */
@Service
public class CommentFilter {

    private final ReviewAiService ai;
    private final VideoContextFactory contexts;
    private final ChangeLogRepository changes;
    private final ChangeFingerprint fingerprints;
    private final AppProperties properties;

    public CommentFilter(ReviewAiService ai, VideoContextFactory contexts,
                         ChangeLogRepository changes, ChangeFingerprint fingerprints,
                         AppProperties properties) {
        this.ai = ai;
        this.contexts = contexts;
        this.changes = changes;
        this.fingerprints = fingerprints;
        this.properties = properties;
    }

    public CommentFilterResult evaluate(Video video, SocialComment comment) {
        VideoContext context = contexts.from(video);
        SocialCommentView view = new SocialCommentView(comment.getPlatform(), comment.getCommentId(),
                comment.getAuthor(), comment.getText(), comment.getPostedAt());

        CommentClassification classification = ai.classify(context, view);
        if (classification == null || classification.type() != TriageType.TECHNICAL
                || classification.confidence() < properties.getAi().getMinTriageConfidence()) {
            return CommentFilterResult.filtered("REJECTED_SUBJECTIVE",
                    "Not technical: " + (classification == null ? "no classification"
                            : classification.rationale()));
        }

        CorrectionExtraction extraction = ai.extractCorrection(context, view);
        if (extraction == null || !extraction.actionable()) {
            return CommentFilterResult.filtered("REJECTED_NOT_ACTIONABLE",
                    "No concrete correction: " + (extraction == null ? "no extraction"
                            : extraction.justification()));
        }
        String segmentKey = trimToNull(extraction.segmentKey());
        String proposed = trimToNull(extraction.proposedNarration());
        if (segmentKey == null || proposed == null
                || extraction.confidence() < properties.getAi().getMinExtractionConfidence()) {
            return CommentFilterResult.filtered("REJECTED_NOT_ACTIONABLE",
                    "The correction is incomplete or below the confidence threshold.");
        }

        Optional<VideoSegment> segment = video.findSegment(segmentKey);
        if (segment.isEmpty()) {
            return CommentFilterResult.filtered("REJECTED_NOT_ACTIONABLE",
                    "Unknown segment '" + segmentKey + "'.");
        }
        if (segment.get().getNarration().strip().equals(proposed.strip())) {
            return CommentFilterResult.filtered("REJECTED_NOT_ACTIONABLE",
                    "The current version already contains this correction.");
        }
        String hash = fingerprints.of(video.getId(), segmentKey, proposed);
        if (!changes.findKnownByHash(hash, ChangeStatus.DEDUP_BLOCKING).isEmpty()) {
            return CommentFilterResult.filtered("REJECTED_DUPLICATE",
                    "This correction is already present in the change log.");
        }
        return CommentFilterResult.actionable(segmentKey, proposed, extraction.confidence());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
