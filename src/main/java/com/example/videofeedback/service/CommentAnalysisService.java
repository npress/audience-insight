package com.example.videofeedback.service;

import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.ai.model.AccuracyAssessment;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.AccuracyVerdict;
import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.ChangeStatus;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.CommentAnalysisStatus;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.TriageType;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The review loop for a single video:
 *
 * <ol>
 *   <li>filter out subjective comments;</li>
 *   <li>extract a concrete correction from technical comments;</li>
 *   <li>de-duplicate on comment id (already handled at ingestion) and on the change hash in the
 *       change log;</li>
 *   <li>fact-check the correction against the last published version of the video;</li>
 *   <li>stage accurate changes for the next publish window.</li>
 * </ol>
 *
 * Nothing here mutates the video: staged changes only reach the published script when
 * {@link PublishService} runs.
 */
@Service
public class CommentAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(CommentAnalysisService.class);

    private final VideoRepository videos;
    private final SocialCommentRepository comments;
    private final ChangeLogRepository changes;
    private final ReviewAiService ai;
    private final VideoContextFactory contexts;
    private final ChangeFingerprint fingerprint;
    private final VideoLockRegistry locks;
    private final TransactionTemplate transaction;
    private final AppProperties properties;
    private final Clock clock;

    public CommentAnalysisService(VideoRepository videos, SocialCommentRepository comments,
                                  ChangeLogRepository changes, ReviewAiService ai,
                                  VideoContextFactory contexts, ChangeFingerprint fingerprint,
                                  VideoLockRegistry locks, PlatformTransactionManager transactionManager,
                                  AppProperties properties, Clock clock) {
        this.videos = videos;
        this.comments = comments;
        this.changes = changes;
        this.ai = ai;
        this.contexts = contexts;
        this.fingerprint = fingerprint;
        this.locks = locks;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.clock = clock;
    }

    public AnalysisReport analyzeVideo(String videoId) {
        AnalysisReport report = locks.withLock(videoId,
                () -> transaction.execute(status -> analyzeInTransaction(videoId)));
        if (report == null) {
            throw new IllegalStateException("Analysis produced no report for video " + videoId);
        }
        return report;
    }

    public List<AnalysisReport> analyzeAllVideos() {
        List<AnalysisReport> reports = new ArrayList<>();
        for (String videoId : videos.findAllIds()) {
            try {
                reports.add(analyzeVideo(videoId));
            } catch (RuntimeException e) {
                log.error("Analysis failed for video {}", videoId, e);
            }
        }
        return reports;
    }

    /**
     * Processes one comment selected by the action queue. This avoids a batch analysis racing ahead
     * of the evaluation filter for other comments on the same video.
     */
    public AnalysisReport analyzeComment(String videoId, Long commentDatabaseId) {
        AnalysisReport report = locks.withLock(videoId,
                () -> transaction.execute(status -> analyzeCommentInTransaction(videoId,
                        commentDatabaseId)));
        if (report == null) {
            throw new IllegalStateException("Analysis produced no report for comment "
                    + commentDatabaseId);
        }
        return report;
    }

    private AnalysisReport analyzeInTransaction(String videoId) {
        Instant startedAt = clock.instant();
        String runId = UUID.randomUUID().toString();
        Video video = videos.findDetailById(videoId)
                .orElseThrow(() -> new NotFoundException("Video " + videoId + " not found"));

        Channel channel = video.getChannel();
        if (channel != null && !channel.isActive()) {
            return new AnalysisReport(videoId, runId, 0, 0, 0, 0, 0, 0, 0, 0,
                    video.getCurrentVersion(), startedAt, clock.instant(),
                    List.of("Channel is inactive; skipped."));
        }

        VideoContext context = contexts.from(video);
        List<SocialComment> candidates = new ArrayList<>();
        candidates.addAll(comments.findForAnalysis(videoId, CommentAnalysisStatus.PENDING));
        candidates.addAll(comments.findForAnalysis(videoId, CommentAnalysisStatus.ACTIONABLE));
        Counters counters = new Counters();
        List<String> notes = new ArrayList<>();
        Instant now = clock.instant();

        for (SocialComment comment : candidates) {
            analyzeOne(video, context, comment, runId, counters, now);
        }

        return report(videoId, runId, context, counters, startedAt, notes);
    }

    private AnalysisReport analyzeCommentInTransaction(String videoId, Long commentDatabaseId) {
        Instant startedAt = clock.instant();
        String runId = UUID.randomUUID().toString();
        Video video = videos.findDetailById(videoId)
                .orElseThrow(() -> new NotFoundException("Video " + videoId + " not found"));
        Counters counters = new Counters();
        List<String> notes = new ArrayList<>();

        if (video.getChannel() != null && !video.getChannel().isActive()) {
            return new AnalysisReport(videoId, runId, 0, 0, 0, 0, 0, 0, 0, 0,
                    video.getCurrentVersion(), startedAt, clock.instant(),
                    List.of("Channel is inactive; skipped."));
        }

        SocialComment comment = comments.findById(commentDatabaseId).orElse(null);
        if (comment == null || !videoId.equals(comment.getVideo().getId())) {
            return new AnalysisReport(videoId, runId, 0, 0, 0, 0, 0, 0, 0, 0,
                    video.getCurrentVersion(), startedAt, clock.instant(),
                    List.of("Comment " + commentDatabaseId + " is not on this video."));
        }
        if (comment.getAnalysisStatus() != CommentAnalysisStatus.PENDING
                && comment.getAnalysisStatus() != CommentAnalysisStatus.ACTIONABLE) {
            return new AnalysisReport(videoId, runId, 0, 0, 0, 0, 0, 0, 0, 0,
                    video.getCurrentVersion(), startedAt, clock.instant(),
                    List.of("Comment " + commentDatabaseId + " is already "
                            + comment.getAnalysisStatus() + "."));
        }

        VideoContext context = contexts.from(video);
        analyzeOne(video, context, comment, runId, counters, clock.instant());
        return report(videoId, runId, context, counters, startedAt, notes);
    }

    private AnalysisReport report(String videoId, String runId, VideoContext context,
                                  Counters counters, Instant startedAt, List<String> notes) {
        return new AnalysisReport(videoId, runId, counters.evaluated, counters.subjective,
                counters.notActionable, counters.duplicate, counters.inaccurate, counters.uncertain,
                counters.staged, counters.failed, context.version(), startedAt, clock.instant(),
                notes);
    }

    private void analyzeOne(Video video, VideoContext context, SocialComment comment, String runId,
                            Counters counters, Instant now) {
        counters.evaluated++;
        SocialCommentView view = new SocialCommentView(comment.getPlatform(),
                comment.getCommentId(), comment.getAuthor(), comment.getText(), comment.getPostedAt());

        CommentClassification classification = classify(context, view);
        if (classification == null) {
            counters.failed++;
            return;
        }
        if (classification.type() != TriageType.TECHNICAL
                || classification.confidence() < properties.getAi().getMinTriageConfidence()) {
            reject(video, comment, runId, ChangeStatus.REJECTED_SUBJECTIVE,
                    "Subjective: " + safe(classification.rationale()),
                    classification.confidence(), context.version(), now);
            counters.subjective++;
            return;
        }

        CorrectionExtraction extraction = extract(context, view);
        if (extraction == null) {
            counters.failed++;
            return;
        }
        String segmentKey = trimToNull(extraction.segmentKey());
        String proposed = trimToNull(extraction.proposedNarration());
        if (!extraction.actionable() || segmentKey == null || proposed == null
                || extraction.confidence() < properties.getAi().getMinExtractionConfidence()) {
            reject(video, comment, runId, ChangeStatus.REJECTED_NOT_ACTIONABLE,
                    "Not actionable: " + safe(firstNonBlank(extraction.justification(), extraction.issueSummary())),
                    classification.confidence(), context.version(), now);
            counters.notActionable++;
            return;
        }

        Optional<VideoSegment> maybeSegment = video.findSegment(segmentKey);
        if (maybeSegment.isEmpty()) {
            reject(video, comment, runId, ChangeStatus.REJECTED_NOT_ACTIONABLE,
                    "Not actionable: unknown segment '" + segmentKey + "'.",
                    classification.confidence(), context.version(), now);
            counters.notActionable++;
            return;
        }
        VideoSegment segment = maybeSegment.get();
        String previous = segment.getNarration();
        if (previous.strip().equals(proposed.strip())) {
            reject(video, comment, runId, ChangeStatus.REJECTED_NOT_ACTIONABLE,
                    "Not actionable: the comment does not change the segment.",
                    classification.confidence(), context.version(), now);
            counters.notActionable++;
            return;
        }

        String hash = fingerprint.of(video.getId(), segment.getSegmentKey(), proposed);
        List<ChangeLogEntry> known = changes.findKnownByHash(hash, ChangeStatus.DEDUP_BLOCKING);
        if (!known.isEmpty()) {
            ChangeLogEntry original = known.getFirst();
            ChangeLogEntry duplicate = ChangeLogEntry.rejected(video, comment, runId,
                    ChangeStatus.REJECTED_DUPLICATE,
                    "Duplicate of change #" + original.getId() + " (" + original.getStatus() + ").",
                    classification.confidence(), now);
            duplicate.setChangeHash(hash);
            duplicate.setSegmentKey(segment.getSegmentKey());
            duplicate.setDuplicateOfId(original.getId());
            changes.save(duplicate);
            comment.markAnalyzed(ChangeStatus.REJECTED_DUPLICATE, context.version(), now);
            counters.duplicate++;
            return;
        }

        CorrectionProposal proposal = new CorrectionProposal(segment.getSegmentKey(), previous,
                proposed, extraction.issueSummary(), extraction.justification(),
                Validation.fraction(extraction.confidence()));
        AccuracyAssessment assessment = assess(context, proposal);
        if (assessment == null) {
            counters.failed++;
            return;
        }
        AccuracyVerdict verdict = assessment.verdict() == null
                ? AccuracyVerdict.UNCERTAIN : assessment.verdict();
        double accuracyConfidence = Validation.fraction(assessment.confidence());

        if (verdict == AccuracyVerdict.INACCURATE) {
            reject(video, comment, runId, ChangeStatus.REJECTED_INACCURATE,
                    "Inaccurate: " + safe(assessment.rationale()),
                    classification.confidence(), context.version(), now);
            counters.inaccurate++;
            return;
        }
        if (verdict != AccuracyVerdict.ACCURATE
                || accuracyConfidence < properties.getAi().getMinAccuracyConfidence()) {
            reject(video, comment, runId, ChangeStatus.REJECTED_UNCERTAIN,
                    "Not verified: " + safe(assessment.rationale()),
                    classification.confidence(), context.version(), now);
            counters.uncertain++;
            return;
        }

        ChangeLogEntry staged = ChangeLogEntry.staged(video, comment, runId, hash,
                new ChangeLogEntry.CorrectionData(segment.getSegmentKey(), previous, proposed,
                        extraction.issueSummary(), extraction.justification()),
                classification.confidence(), accuracyConfidence, now);
        changes.save(staged);
        comment.markAnalyzed(ChangeStatus.STAGED, context.version(), now);
        counters.staged++;
    }

    private void reject(Video video, SocialComment comment, String runId, ChangeStatus status,
                        String rationale, double triageConfidence, int videoVersion, Instant now) {
        changes.save(ChangeLogEntry.rejected(video, comment, runId, status, rationale,
                Validation.fraction(triageConfidence), now));
        comment.markAnalyzed(status, videoVersion, now);
    }

    private CommentClassification classify(VideoContext video, SocialCommentView comment) {
        try {
            return ai.classify(video, comment);
        } catch (RuntimeException e) {
            log.error("Triage failed for comment {}", comment.commentId(), e);
            return null;
        }
    }

    private CorrectionExtraction extract(VideoContext video, SocialCommentView comment) {
        try {
            return ai.extractCorrection(video, comment);
        } catch (RuntimeException e) {
            log.error("Correction extraction failed for comment {}", comment.commentId(), e);
            return null;
        }
    }

    private AccuracyAssessment assess(VideoContext video, CorrectionProposal proposal) {
        try {
            return ai.assessAccuracy(video, proposal);
        } catch (RuntimeException e) {
            log.error("Accuracy check failed for segment {}", proposal.segmentKey(), e);
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String safe(String value) {
        return value == null ? "" : value.strip();
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private static final class Counters {
        private int evaluated;
        private int subjective;
        private int notActionable;
        private int duplicate;
        private int inaccurate;
        private int uncertain;
        private int staged;
        private int failed;
    }
}
