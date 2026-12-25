package com.example.videofeedback.queue;

import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.CommentAnalysisStatus;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.filter.CommentFilter;
import com.example.videofeedback.filter.CommentFilterResult;
import com.example.videofeedback.filter.SpamCheck;
import com.example.videofeedback.filter.SpamFilter;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.service.CommentAnalysisService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Queue worker. Evaluation messages run the cheap spam gate and then the semantic actionability
 * filter; action messages run fact-checking and staging. The action message is published only after
 * the filter transaction commits, so a fast consumer cannot observe a still-PENDING row.
 */
@Component
@ConditionalOnProperty(prefix = "app.queues", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class CommentQueueConsumer {

    private static final Logger log = LoggerFactory.getLogger(CommentQueueConsumer.class);

    private final SocialCommentRepository comments;
    private final VideoRepository videos;
    private final SpamFilter spamFilter;
    private final CommentFilter commentFilter;
    private final CommentAnalysisService analysis;
    private final RabbitCommentQueuePublisher publisher;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final JsonMapper mapper = new JsonMapper();

    public CommentQueueConsumer(SocialCommentRepository comments, VideoRepository videos,
                                SpamFilter spamFilter, CommentFilter commentFilter,
                                CommentAnalysisService analysis, RabbitCommentQueuePublisher publisher,
                                PlatformTransactionManager transactionManager, Clock clock) {
        this.comments = comments;
        this.videos = videos;
        this.spamFilter = spamFilter;
        this.commentFilter = commentFilter;
        this.analysis = analysis;
        this.publisher = publisher;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public void onMessage(CommentStage stage, byte[] body) {
        CommentQueuedMessage message = decode(body);
        if (stage == CommentStage.EVALUATION) {
            evaluate(message);
        } else {
            analyze(message);
        }
    }

    private void evaluate(CommentQueuedMessage message) {
        CommentFilterResult result = transaction.execute(status -> evaluateInTransaction(message));
        if (result != null && result.actionable()) {
            publisher.enqueue(message.withStage(CommentStage.ACTION));
            log.info("Comment {} passed evaluation; queued for action (segment {})",
                    message.commentId(), result.segmentKey());
        }
    }

    private CommentFilterResult evaluateInTransaction(CommentQueuedMessage message) {
        SocialComment comment = comments.findById(message.commentDatabaseId()).orElse(null);
        if (comment == null) {
            log.warn("Dropping queue message for missing comment row {} (comment id {})",
                    message.commentDatabaseId(), message.commentId());
            return null;
        }
        requireMatchingAccountKey(message, comment);
        if (comment.getAnalysisStatus() != CommentAnalysisStatus.PENDING) {
            log.debug("Skipping comment {} already in status {}", message.commentId(),
                    comment.getAnalysisStatus());
            return null;
        }

        SpamCheck spam = spamFilter.check(comment.getText());
        if (spam.spam()) {
            String outcome = spam.reason().startsWith("blank") ? "REJECTED_BLANK" : "REJECTED_SPAM";
            comment.markFiltered(outcome, clock.instant());
            comments.save(comment);
            log.info("Filtered comment {} as {}: {}", message.commentId(), outcome, spam.reason());
            return null;
        }

        Video video = videos.findDetailById(message.videoId()).orElse(null);
        if (video == null) {
            throw new IllegalStateException("Video " + message.videoId()
                    + " no longer exists for comment " + message.commentId());
        }
        CommentFilterResult result = commentFilter.evaluate(video, comment);
        if (result.actionable()) {
            comment.markActionable(clock.instant());
        } else {
            comment.markFiltered(result.outcome(), clock.instant());
        }
        comments.save(comment);
        return result;
    }

    private void analyze(CommentQueuedMessage message) {
        SocialComment comment = comments.findById(message.commentDatabaseId()).orElse(null);
        if (comment == null) {
            log.warn("Dropping action message for missing comment row {} (comment id {})",
                    message.commentDatabaseId(), message.commentId());
            return;
        }
        requireMatchingAccountKey(message, comment);
        if (comment.getAnalysisStatus() != CommentAnalysisStatus.ACTIONABLE) {
            log.debug("Skipping action for comment {} in status {}", message.commentId(),
                    comment.getAnalysisStatus());
            return;
        }
        analysis.analyzeComment(message.videoId(), message.commentDatabaseId());
    }

    private static void requireMatchingAccountKey(CommentQueuedMessage message,
                                                   SocialComment comment) {
        AccountKey expected = AccountKey.from(comment.getChannel(), comment.getPlatform());
        if (message.accountKey() != null && !message.accountKey().equals(expected)) {
            throw new IllegalArgumentException("Queue message account key does not match comment "
                    + message.commentId());
        }
    }

    private CommentQueuedMessage decode(byte[] body) {
        try {
            CommentQueuedMessage message = mapper.readValue(
                    new String(body, StandardCharsets.UTF_8), CommentQueuedMessage.class);
            if (message.commentDatabaseId() == null || message.videoId() == null) {
                throw new IllegalArgumentException("Queue message is missing comment/video keys");
            }
            return message;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Unreadable comment queue message", e);
        }
    }
}
