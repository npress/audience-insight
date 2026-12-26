package com.example.videofeedback.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.TriageType;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.service.ChangeFingerprint;
import com.example.videofeedback.service.VideoContextFactory;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CommentFilterTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ReviewAiService ai;

    @Mock
    private ChangeLogRepository changes;

    private CommentFilter filter;
    private Video video;
    private SocialComment comment;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        filter = new CommentFilter(ai, new VideoContextFactory(), changes,
                new ChangeFingerprint(), properties);
        video = new Video("video-1", "Build tutorial", "YouTube", "ext-1", NOW);
        video.addSegment(new VideoSegment("code-sample", 0, "Build",
                "Run npm run build to compile the project."));
        comment = new SocialComment("comment-1", "YouTube", video, "viewer",
                "The build command is wrong: npm run build -> npm run compile", NOW, NOW);
    }

    @Test
    void subjectiveCommentsAreFilteredBeforeAnyExtraction() {
        when(ai.classify(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CommentClassification(TriageType.SUBJECTIVE, 0.98, "Praise"));

        CommentFilterResult result = filter.evaluate(video, comment);

        assertThat(result.actionable()).isFalse();
        assertThat(result.outcome()).isEqualTo("REJECTED_SUBJECTIVE");
    }

    @Test
    void aConcreteNewCorrectionIsActionable() {
        when(changes.findKnownByHash(any(), any())).thenReturn(List.of());
        when(ai.classify(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "Command"));
        when(ai.extractCorrection(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CorrectionExtraction(true, "code-sample",
                        "Run npm run compile to compile the project.", "Wrong command",
                        "Fix command", 0.94));

        CommentFilterResult result = filter.evaluate(video, comment);

        assertThat(result.actionable()).isTrue();
        assertThat(result.segmentKey()).isEqualTo("code-sample");
    }

    @Test
    void aCorrectionAlreadyInTheChangeLogIsNotActionable() {
        when(changes.findKnownByHash(any(), any()))
                .thenReturn(List.of(mock(ChangeLogEntry.class)));
        when(ai.classify(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "Command"));
        when(ai.extractCorrection(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CorrectionExtraction(true, "code-sample",
                        "Run npm run compile to compile the project.", "Wrong command",
                        "Fix command", 0.94));

        CommentFilterResult result = filter.evaluate(video, comment);

        assertThat(result.actionable()).isFalse();
        assertThat(result.outcome()).isEqualTo("REJECTED_DUPLICATE");
    }

    @Test
    void aCorrectionAlreadyInTheCurrentVersionIsNotActionable() {
        when(ai.classify(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CommentClassification(TriageType.TECHNICAL, 0.95, "Command"));
        when(ai.extractCorrection(any(VideoContext.class), any(SocialCommentView.class)))
                .thenReturn(new CorrectionExtraction(true, "code-sample",
                        "Run npm run build to compile the project.", "Already fixed",
                        "Already fixed", 0.94));

        CommentFilterResult result = filter.evaluate(video, comment);

        assertThat(result.actionable()).isFalse();
        assertThat(result.outcome()).isEqualTo("REJECTED_NOT_ACTIONABLE");
    }
}
