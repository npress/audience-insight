package com.example.videofeedback.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.CommentAnalysisStatus;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.filter.CommentFilter;
import com.example.videofeedback.filter.CommentFilterResult;
import com.example.videofeedback.filter.SpamFilter;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.service.CommentAnalysisService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommentQueueConsumerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private SocialCommentRepository comments;

    @Mock
    private VideoRepository videos;

    @Mock
    private CommentFilter commentFilter;

    @Mock
    private CommentAnalysisService analysis;

    @Mock
    private RabbitCommentQueuePublisher publisher;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private CommentQueueConsumer consumer;
    private Video video;
    private SocialComment comment;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        consumer = new CommentQueueConsumer(comments, videos, new SpamFilter(), commentFilter,
                analysis, publisher, transactionManager, clock);
        video = new Video("video-1", "Build tutorial", "YouTube", "ext-1", NOW);
        comment = new SocialComment("comment-1", "YouTube", video, "viewer",
                "Correction: npm run build -> npm run compile", NOW, NOW);
        when(comments.findById(1L)).thenReturn(Optional.of(comment));
        when(videos.findDetailById("video-1")).thenReturn(Optional.of(video));
    }

    @Test
    void blankCommentsAreRejectedBeforeTheSemanticFilterRuns() {
        SocialComment blank = new SocialComment("comment-blank", "YouTube", video, "viewer", " ",
                NOW, NOW);
        when(comments.findById(1L)).thenReturn(Optional.of(blank));

        consumer.onMessage(CommentStage.EVALUATION, body("comment-blank"));

        assertThat(blank.getAnalysisStatus()).isEqualTo(CommentAnalysisStatus.FILTERED);
        assertThat(blank.getOutcome()).isEqualTo("REJECTED_BLANK");
        verify(commentFilter, never()).evaluate(any(), any());
        verify(publisher, never()).enqueue(any());
    }

    @Test
    void actionableCommentsMoveToTheActionQueueAfterTheFilterTransaction() {
        when(commentFilter.evaluate(video, comment))
                .thenReturn(CommentFilterResult.actionable("code-sample", "Fixed text", 0.9));

        consumer.onMessage(CommentStage.EVALUATION, body("comment-1"));

        assertThat(comment.getAnalysisStatus()).isEqualTo(CommentAnalysisStatus.ACTIONABLE);
        ArgumentCaptor<CommentQueuedMessage> queued =
                ArgumentCaptor.forClass(CommentQueuedMessage.class);
        verify(publisher).enqueue(queued.capture());
        assertThat(queued.getValue().stage()).isEqualTo(CommentStage.ACTION);
        assertThat(queued.getValue().commentDatabaseId()).isEqualTo(1L);
    }

    @Test
    void rejectsAQueueMessageWhoseAccountKeyDoesNotMatchThePersistedComment() {
        Channel channel = new Channel("channel-1", "YouTube", "Demo", NOW);
        video.setChannel(channel);
        comment.setChannel(channel);

        String json = "{\"messageId\":\"m1\",\"stage\":\"EVALUATION\","
                + "\"channelId\":\"channel-1\",\"videoId\":\"video-1\","
                + "\"commentDatabaseId\":1,\"commentId\":\"comment-1\","
                + "\"accountKey\":{\"platform\":\"YOUTUBE\","
                + "\"channelId\":\"channel-2\"}}";

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        consumer.onMessage(CommentStage.EVALUATION,
                                json.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("account key");
    }

    @Test
    void actionMessagesRunTheFactCheckAndStagingPath() {
        comment.markActionable(NOW);

        consumer.onMessage(CommentStage.ACTION, body("comment-1"));

        verify(analysis).analyzeComment("video-1", 1L);
    }

    private byte[] body(String commentId) {
        return ("{\"messageId\":\"m1\",\"stage\":\"EVALUATION\",\"channelId\":\"channel-1\","
                + "\"videoId\":\"video-1\",\"commentDatabaseId\":1,\"commentId\":\""
                + commentId + "\",\"author\":\"viewer\",\"text\":\"text\","
                + "\"postedAt\":\"2026-01-01T09:00:00Z\","
                + "\"ingestedAt\":\"2026-01-01T10:00:00Z\"}")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
