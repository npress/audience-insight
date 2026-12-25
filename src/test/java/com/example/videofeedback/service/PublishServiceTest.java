package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.videofeedback.adapter.PublishReceipt;
import com.example.videofeedback.adapter.PublishRequest;
import com.example.videofeedback.adapter.VideoPublisher;
import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.ChangeStatus;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.domain.VideoVersion;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.repository.VideoVersionRepository;
import java.time.Clock;
import java.time.Duration;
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
class PublishServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private VideoRepository videos;

    @Mock
    private ChangeLogRepository changes;

    @Mock
    private VideoVersionRepository versions;

    @Mock
    private VideoPublisher publisher;

    @Mock
    private SettingsService settings;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final VideoLockRegistry locks = new VideoLockRegistry();

    private PublishService service;
    private Channel channel;
    private Video video;
    private VideoSegment segment;

    @BeforeEach
    void setUp() {
        service = new PublishService(videos, changes, versions, publisher, locks, settings,
                transactionManager, clock);
        initializeVideo();
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(videos.findDetailById("video-1")).thenReturn(Optional.of(video));
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED)).thenReturn(List.of());
        when(changes.findVideoIdsByStatus(ChangeStatus.STAGED)).thenReturn(List.of());
        when(settings.publishInterval()).thenReturn(Duration.ofHours(4));
        when(versions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void noStagedChangesSkipsPublication() {
        PublishReport report = service.publishVideo("video-1");

        assertThat(report.republished()).isFalse();
        assertThat(report.summary()).contains("No changes in the change log");
        verifyNoInteractions(publisher);
        verify(versions, never()).save(any());
    }

    @Test
    void fixesTheTextBeforeThePublisherReceivesTheSnapshot() {
        ChangeLogEntry entry = staged("Run npm run compile.", NOW);
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED))
                .thenReturn(List.of(entry));
        when(publisher.publish(any()))
                .thenReturn(new PublishReceipt("yt-revision-1", NOW));

        PublishReport report = service.publishVideo("video-1");

        assertThat(report.republished()).isTrue();
        assertThat(report.fromVersion()).isZero();
        assertThat(report.toVersion()).isEqualTo(1);
        assertThat(segment.getNarration()).isEqualTo("Run npm run compile.");
        assertThat(entry.getStatus()).isEqualTo(ChangeStatus.APPLIED);
        assertThat(entry.getFromVersion()).isZero();
        assertThat(entry.getToVersion()).isEqualTo(1);
        assertThat(entry.getAppliedAt()).isEqualTo(NOW);
        assertThat(entry.getComment().getOutcome()).isEqualTo("APPLIED");

        ArgumentCaptor<PublishRequest> request = ArgumentCaptor.forClass(PublishRequest.class);
        verify(publisher).publish(request.capture());
        assertThat(request.getValue().version()).isEqualTo(1);
        assertThat(request.getValue().channelId()).isEqualTo("channel-1");
        assertThat(request.getValue().accountKey().platform().name()).isEqualTo("YOUTUBE");
        assertThat(request.getValue().segments()).singleElement().satisfies(sent ->
                assertThat(sent.narration()).isEqualTo("Run npm run compile."));

        ArgumentCaptor<VideoVersion> version = ArgumentCaptor.forClass(VideoVersion.class);
        verify(versions).save(version.capture());
        assertThat(version.getValue().getVersionNumber()).isEqualTo(1);
        assertThat(version.getValue().getPublisherReceipt()).isEqualTo("yt-revision-1");
        assertThat(version.getValue().getAppliedChangeCount()).isEqualTo(1);
    }

    @Test
    void channelCadenceDefersAnEarlyPublish() {
        video.setLastPublishedAt(NOW.minus(Duration.ofMinutes(30)));
        channel.setPublishInterval(Duration.ofHours(1), NOW);
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED))
                .thenReturn(List.of(staged("Run npm run compile.", NOW)));
        when(changes.findVideoIdsByStatus(ChangeStatus.STAGED)).thenReturn(List.of("video-1"));

        PublishReport report = service.publishDue().getFirst();

        assertThat(report.republished()).isFalse();
        assertThat(report.summary()).contains("1 hour", "deferred");
        assertThat(video.getCurrentVersion()).isZero();
        verifyNoInteractions(publisher);
    }

    @Test
    void stagedChangesOlderThanTheLastUploadAreIgnored() {
        video.setLastPublishedAt(NOW);
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED))
                .thenReturn(List.of(staged("Run npm run compile.", NOW.minus(Duration.ofHours(1)))));

        PublishReport report = service.publishVideo("video-1");

        assertThat(report.republished()).isFalse();
        assertThat(report.summary()).contains("No changes in the change log");
        verifyNoInteractions(publisher);
        verify(versions, never()).save(any());
    }

    @Test
    void staleChangeIsRejectedWithoutPublishing() {
        ChangeLogEntry entry = ChangeLogEntry.staged(video, comment(NOW), "run-1", "hash-1",
                new ChangeLogEntry.CorrectionData("code-sample", "old text that no longer exists",
                        "Run npm run compile.", "Fix build", "Accurate"), 0.9, 0.9, NOW);
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED))
                .thenReturn(List.of(entry));

        PublishReport report = service.publishVideo("video-1");

        assertThat(report.republished()).isFalse();
        assertThat(report.stale()).isEqualTo(1);
        assertThat(entry.getStatus()).isEqualTo(ChangeStatus.REJECTED_STALE);
        assertThat(segment.getNarration()).isEqualTo("Run npm run build.");
        assertThat(video.getCurrentVersion()).isZero();
        verifyNoInteractions(publisher);
        verify(versions, never()).save(any());
    }

    @Test
    void publisherFailureLeavesTheVersionUnchanged() {
        when(changes.findForVideoByStatus("video-1", ChangeStatus.STAGED))
                .thenReturn(List.of(staged("Run npm run compile.", NOW)));
        when(publisher.publish(any())).thenThrow(new PublishingFailedException("YouTube unavailable"));

        assertThatThrownBy(() -> service.publishVideo("video-1"))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("rejected");

        assertThat(video.getCurrentVersion()).isZero();
        verify(versions, never()).save(any());
    }

    private void initializeVideo() {
        channel = new Channel("channel-1", "YouTube", "Test channel", NOW);
        video = new Video("video-1", "Test video", "YouTube", "yt-1", NOW);
        video.setChannel(channel);
        segment = new VideoSegment("code-sample", 0, "Build", "Run npm run build.");
        video.addSegment(segment);
    }

    private ChangeLogEntry staged(String proposed, Instant createdAt) {
        return ChangeLogEntry.staged(video, comment(createdAt), "run-1", "hash-" + proposed,
                new ChangeLogEntry.CorrectionData("code-sample", segment.getNarration(), proposed,
                        "Fix build", "Accurate"), 0.9, 0.9, createdAt);
    }

    private SocialComment comment(Instant at) {
        return new SocialComment("comment-1", "YouTube", video, "viewer", "Correction", null, at);
    }
}
