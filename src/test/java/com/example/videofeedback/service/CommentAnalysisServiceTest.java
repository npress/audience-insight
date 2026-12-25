package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.ai.model.AccuracyAssessment;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.AccuracyVerdict;
import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.ChangeStatus;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommentAnalysisServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private VideoRepository videos;

    @Mock
    private SocialCommentRepository comments;

    @Mock
    private ChangeLogRepository changes;

    @Mock
    private ReviewAiService ai;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AppProperties properties = new AppProperties();
    private CommentAnalysisService service;
    private Video video;
    private VideoSegment segment;
    private SocialComment comment;

    @BeforeEach
    void setUp() {
        service = new CommentAnalysisService(videos, comments, changes, ai,
                new VideoContextFactory(), new ChangeFingerprint(), new VideoLockRegistry(),
                transactionManager, properties, clock);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        video = new Video("video-1", "Test video", "YouTube", "yt-1", NOW);
        segment = new VideoSegment("code-sample", 0, "Build", "Run npm run build.");
        video.addSegment(segment);
        comment = new SocialComment("comment-1", "YouTube", video, "viewer",
                "Correction: npm run build -> npm run compile", NOW, NOW);
        when(videos.findDetailById("video-1")).thenReturn(Optional.of(video));
        when(comments.findForAnalysis("video-1", CommentAnalysisStatus.PENDING))
                .thenReturn(List.of(comment));
        when(changes.findKnownByHash(anyString(), any())).thenReturn(List.of());
        when(changes.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void filtersOutSubjectiveComments() {
        when(ai.classify(any(), any()))
                .thenReturn(new CommentClassification(TriageType.SUBJECTIVE, 0.95, "opinion"));

        AnalysisReport report = service.analyzeVideo("video-1");

        assertThat(report.evaluated()).isEqualTo(1);
        assertThat(report.subjective()).isEqualTo(1);
        assertThat(report.staged()).isZero();
        assertThat(savedChange().getStatus()).isEqualTo(ChangeStatus.REJECTED_SUBJECTIVE);
        assertThat(comment.getOutcome()).isEqualTo("REJECTED_SUBJECTIVE");
        verify(ai, never()).extractCorrection(any(), any());
    }

    @Test
    void stagesAnAccurateTechnicalCorrection() {
        when(ai.classify(any(), any()))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "technical"));
        when(ai.extractCorrection(any(), any()))
                .thenReturn(new CorrectionExtraction(true, "code-sample", "Run npm run compile.",
                        "Wrong command", "The replacement command is correct.", 0.95));
        when(ai.assessAccuracy(any(), any()))
                .thenReturn(new AccuracyAssessment(AccuracyVerdict.ACCURATE, 0.95, "verified"));

        AnalysisReport report = service.analyzeVideo("video-1");

        assertThat(report.staged()).isEqualTo(1);
        assertThat(report.failed()).isZero();
        ChangeLogEntry staged = savedChange();
        assertThat(staged.getStatus()).isEqualTo(ChangeStatus.STAGED);
        assertThat(staged.getSegmentKey()).isEqualTo("code-sample");
        assertThat(staged.getPreviousNarration()).isEqualTo("Run npm run build.");
        assertThat(staged.getProposedNarration()).isEqualTo("Run npm run compile.");
        assertThat(comment.getOutcome()).isEqualTo("STAGED");
        verify(ai).assessAccuracy(any(), any());
    }

    @Test
    void duplicateChangeHashesAreRejectedBeforeTheAccuracyCheck() {
        ChangeLogEntry original = ChangeLogEntry.rejected(video, comment, "old-run",
                ChangeStatus.APPLIED, "already applied", 0.9, NOW);
        when(ai.classify(any(), any()))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "technical"));
        when(ai.extractCorrection(any(), any()))
                .thenReturn(new CorrectionExtraction(true, "code-sample", "Run npm run compile.",
                        "Wrong command", "The replacement command is correct.", 0.95));
        when(changes.findKnownByHash(anyString(), any())).thenReturn(List.of(original));

        AnalysisReport report = service.analyzeVideo("video-1");

        assertThat(report.duplicate()).isEqualTo(1);
        assertThat(savedChange().getStatus()).isEqualTo(ChangeStatus.REJECTED_DUPLICATE);
        assertThat(comment.getOutcome()).isEqualTo("REJECTED_DUPLICATE");
        verify(ai, never()).assessAccuracy(any(), any());
    }

    @Test
    void anInaccurateCorrectionIsRejected() {
        when(ai.classify(any(), any()))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "technical"));
        when(ai.extractCorrection(any(), any()))
                .thenReturn(new CorrectionExtraction(true, "code-sample", "Run npm run bundle.",
                        "Wrong command", "The replacement command is different.", 0.95));
        when(ai.assessAccuracy(any(), any()))
                .thenReturn(new AccuracyAssessment(AccuracyVerdict.INACCURATE, 0.95, "wrong"));

        AnalysisReport report = service.analyzeVideo("video-1");

        assertThat(report.inaccurate()).isEqualTo(1);
        assertThat(savedChange().getStatus()).isEqualTo(ChangeStatus.REJECTED_INACCURATE);
        assertThat(comment.getOutcome()).isEqualTo("REJECTED_INACCURATE");
        assertThat(segment.getNarration()).isEqualTo("Run npm run build.");
    }

    private ChangeLogEntry savedChange() {
        ArgumentCaptor<ChangeLogEntry> saved = ArgumentCaptor.forClass(ChangeLogEntry.class);
        verify(changes).save(saved.capture());
        return saved.getValue();
    }
}
