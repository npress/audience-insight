package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.queue.ChannelTrafficTracker;
import com.example.videofeedback.queue.CommentEnqueuer;
import com.example.videofeedback.repository.ChannelRepository;
import com.example.videofeedback.repository.SocialCommentRepository;
import com.example.videofeedback.repository.VideoRepository;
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
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommentIngestionServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private VideoRepository videos;

    @Mock
    private SocialCommentRepository comments;

    @Mock
    private ChannelRepository channels;

    @Mock
    private CommentEnqueuer enqueuer;

    @Mock
    private ChannelTrafficTracker traffic;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private CommentIngestionService service;
    private Video video;
    private Channel channel;

    @BeforeEach
    void setUp() {
        service = new CommentIngestionService(videos, comments, channels, enqueuer, traffic, clock);
        channel = new Channel("channel-1", "YouTube", "Test channel", NOW);
        video = new Video("video-1", "Test video", "YouTube", "yt-1", NOW);
        video.setChannel(channel);

        when(videos.findDetailById("video-1")).thenReturn(Optional.of(video));
        when(channels.findById("channel-1")).thenReturn(Optional.of(channel));
        when(comments.existsByPlatformAndCommentId("YouTube", "comment-1")).thenReturn(false);
        when(comments.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void storesANewCommentUsingTheChannelPlatform() {
        IngestResult result = service.ingest("video-1",
                new IngestComment("comment-1", "channel-1", "viewer", "Correction: build -> compile",
                        NOW));

        assertThat(result).isEqualTo(IngestResult.INGESTED);
        ArgumentCaptor<SocialComment> saved = ArgumentCaptor.forClass(SocialComment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getCommentId()).isEqualTo("comment-1");
        assertThat(saved.getValue().getPlatform()).isEqualTo("YouTube");
        assertThat(saved.getValue().getChannel()).isSameAs(channel);
        assertThat(saved.getValue().getText()).isEqualTo("Correction: build -> compile");
        assertThat(saved.getValue().getIngestedAt()).isEqualTo(NOW);
        verify(traffic).record("channel-1");
        verify(enqueuer).enqueue(any());
    }

    @Test
    void duplicateCommentIdIsNotStoredTwice() {
        when(comments.existsByPlatformAndCommentId("YouTube", "comment-1")).thenReturn(true);

        IngestResult result = service.ingest("video-1",
                new IngestComment("comment-1", "channel-1", "viewer", "Anything", NOW));

        assertThat(result).isEqualTo(IngestResult.ALREADY_KNOWN);
        verify(comments, never()).save(any());
        verify(enqueuer, never()).enqueue(any());
    }

    @Test
    void aConcurrentDuplicateIsTreatedAsAlreadyKnown() {
        when(comments.save(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        IngestResult result = service.ingest("video-1",
                new IngestComment("comment-1", "channel-1", "viewer", "Anything", NOW));

        assertThat(result).isEqualTo(IngestResult.ALREADY_KNOWN);
    }

    @Test
    void commentsForAnInactiveChannelAreRejected() {
        channel.deactivate(NOW);

        assertThatThrownBy(() -> service.ingest("video-1",
                new IngestComment("comment-1", "channel-1", "viewer", "Anything", NOW)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not active");

        verify(comments, never()).save(any());
    }

    @Test
    void blankCommentIdsAreRejectedBeforeAnyDatabaseWrite() {
        assertThatThrownBy(() -> service.ingest("video-1",
                new IngestComment(" ", "channel-1", "viewer", "Anything", NOW)))
                .isInstanceOf(IllegalArgumentException.class);

        verify(comments, never()).existsByPlatformAndCommentId(any(), any());
        verify(comments, never()).save(any());
    }

    @Test
    void unknownVideoIsReportedAsNotFound() {
        when(videos.findDetailById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ingest("missing",
                new IngestComment("comment-1", "channel-1", "viewer", "Anything", NOW)))
                .isInstanceOf(NotFoundException.class);
    }
}
