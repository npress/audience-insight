package com.example.videofeedback.service;

import com.example.videofeedback.adapter.PublishReceipt;
import com.example.videofeedback.adapter.PublishRequest;
import com.example.videofeedback.adapter.VideoPublisher;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.ChangeLogEntry;
import com.example.videofeedback.domain.ChangeStatus;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import com.example.videofeedback.domain.VideoVersion;
import com.example.videofeedback.repository.ChangeLogRepository;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.repository.VideoVersionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fixes the video's script text by applying staged, fact-checked corrections, then republishes the
 * corrected snapshot. This is the only place that mutates the script, so "the last published
 * version" is always exactly what viewers can currently see. The text is changed before the
 * platform call; if the platform rejects the republish the transaction rolls back and the changes
 * stay staged for the next window.
 *
 * <p>The republish is throttled by the scheduler: staged changes accumulate until the configured
 * window elapses, then all of them are applied in one new version.
 */
@Service
public class PublishService {

    private static final Logger log = LoggerFactory.getLogger(PublishService.class);
    private static final String NO_CHANGES =
            "No changes in the change log since the last published version; publication skipped.";

    private final VideoRepository videos;
    private final ChangeLogRepository changes;
    private final VideoVersionRepository versions;
    private final VideoPublisher publisher;
    private final VideoLockRegistry locks;
    private final SettingsService settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public PublishService(VideoRepository videos, ChangeLogRepository changes,
                          VideoVersionRepository versions, VideoPublisher publisher,
                          VideoLockRegistry locks, SettingsService settings,
                          PlatformTransactionManager transactionManager, Clock clock) {
        this.videos = videos;
        this.changes = changes;
        this.versions = versions;
        this.publisher = publisher;
        this.locks = locks;
        this.settings = settings;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Publishes every video that has staged changes and whose channel cadence is due. */
    public List<PublishReport> publishDue() {
        List<PublishReport> reports = new ArrayList<>();
        for (String videoId : changes.findVideoIdsByStatus(ChangeStatus.STAGED)) {
            try {
                PublishReport report = locks.withLock(videoId,
                        () -> transaction.execute(status -> publishDueInTransaction(videoId)));
                if (report != null) {
                    reports.add(report);
                }
            } catch (RuntimeException e) {
                log.error("Publish failed for video {}", videoId, e);
            }
        }
        return reports;
    }

    /** Manual publish: still refuses to publish when the change log has nothing new. */
    public PublishReport publishVideo(String videoId) {
        PublishReport report = locks.withLock(videoId,
                () -> transaction.execute(status -> publishInTransaction(videoId)));
        if (report == null) {
            throw new IllegalStateException("Publish produced no report for video " + videoId);
        }
        return report;
    }

    private PublishReport publishInTransaction(String videoId) {
        Video video = load(videoId);
        int fromVersion = video.getCurrentVersion();
        List<ChangeLogEntry> staged = pendingChanges(video);
        if (staged.isEmpty()) {
            return PublishReport.nothing(videoId, fromVersion, NO_CHANGES);
        }
        if (isInactive(video)) {
            return PublishReport.nothing(videoId, fromVersion, "Channel is inactive; nothing published.");
        }
        return applyAndPublish(video, fromVersion, staged, clock.instant());
    }

    private PublishReport publishDueInTransaction(String videoId) {
        Video video = load(videoId);
        int fromVersion = video.getCurrentVersion();
        List<ChangeLogEntry> staged = pendingChanges(video);
        if (staged.isEmpty()) {
            return PublishReport.nothing(videoId, fromVersion, NO_CHANGES);
        }
        if (isInactive(video)) {
            return PublishReport.nothing(videoId, fromVersion, "Channel is inactive; nothing published.");
        }
        Duration interval = effectiveInterval(video.getChannel());
        Instant now = clock.instant();
        if (!isDue(video, interval, now)) {
            return PublishReport.nothing(videoId, fromVersion,
                    "Channel cadence is every " + DurationParser.humanize(interval)
                            + "; last published at " + video.getLastPublishedAt()
                            + ". Publication deferred.");
        }
        return applyAndPublish(video, fromVersion, staged, now);
    }

    private PublishReport applyAndPublish(Video video, int fromVersion, List<ChangeLogEntry> staged,
                                          Instant now) {
        String videoId = video.getId();
        int toVersion = fromVersion + 1;
        List<ChangeLogEntry> applied = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int stale = 0;

        for (ChangeLogEntry entry : staged) {
            Optional<VideoSegment> segment = video.findSegment(entry.getSegmentKey());
            if (segment.isEmpty()
                    || !Objects.equals(segment.get().getNarration(), entry.getPreviousNarration())) {
                entry.setStatus(ChangeStatus.REJECTED_STALE);
                entry.setRationale("The segment changed before publishing, so the change must be "
                        + "re-evaluated against version " + fromVersion + ".");
                if (entry.getComment() != null) {
                    entry.getComment().reopen(ChangeStatus.REJECTED_STALE, now);
                }
                stale++;
                notes.add("Stale change #" + entry.getId() + " on segment '" + entry.getSegmentKey() + "'.");
                continue;
            }
            segment.get().setNarration(entry.getProposedNarration());
            applied.add(entry);
        }

        if (applied.isEmpty()) {
            video.touch(now);
            return new PublishReport(videoId, fromVersion, fromVersion, staged.size(), 0, stale, false,
                    "No applicable staged changes.", null, notes);
        }

        List<VideoContext.SegmentView> snapshot = video.getSegments().stream()
                .sorted(Comparator.comparingInt(VideoSegment::getPosition))
                .map(segment -> new VideoContext.SegmentView(
                        segment.getSegmentKey(), segment.getHeading(), segment.getNarration()))
                .toList();

        PublishReceipt receipt;
        try {
            receipt = publisher.publish(new PublishRequest(videoId, toVersion, video.getTitle(),
                    video.getPlatform(), AccountKey.from(video.getChannel(), video.getPlatform()),
                    video.getExternalId(), snapshot));
        } catch (RuntimeException e) {
            // Roll back the script edits: the changes remain staged for the next window.
            throw new PublishingFailedException(
                    "Publisher rejected video " + videoId + " version " + toVersion, e);
        }

        video.setCurrentVersion(toVersion);
        video.setLastPublishedAt(now);
        video.touch(now);

        String summary = summarise(applied);
        for (ChangeLogEntry entry : applied) {
            entry.setStatus(ChangeStatus.APPLIED);
            entry.setFromVersion(fromVersion);
            entry.setToVersion(toVersion);
            entry.setAppliedAt(now);
            if (entry.getComment() != null) {
                entry.getComment().markAnalyzed(ChangeStatus.APPLIED, toVersion, now);
            }
        }
        versions.save(new VideoVersion(video, toVersion, now, summary,
                receipt.externalRevisionId(), applied.size()));

        log.info("Video {} republished as version {} ({} applied, {} stale)", videoId, toVersion,
                applied.size(), stale);
        return new PublishReport(videoId, fromVersion, toVersion, staged.size(), applied.size(), stale,
                true, summary, receipt.publishedAt() == null ? now : receipt.publishedAt(), notes);
    }

    private Video load(String videoId) {
        return videos.findDetailById(videoId)
                .orElseThrow(() -> new NotFoundException("Video " + videoId + " not found"));
    }

    /** Staged changes that are newer than the last published version. */
    private List<ChangeLogEntry> pendingChanges(Video video) {
        List<ChangeLogEntry> staged =
                changes.findForVideoByStatus(video.getId(), ChangeStatus.STAGED);
        Instant lastPublished = video.getLastPublishedAt();
        if (lastPublished == null) {
            return staged;
        }
        return staged.stream()
                .filter(entry -> entry.getCreatedAt() == null
                        || entry.getCreatedAt().isAfter(lastPublished))
                .toList();
    }

    private static boolean isInactive(Video video) {
        Channel channel = video.getChannel();
        return channel != null && !channel.isActive();
    }

    private Duration effectiveInterval(Channel channel) {
        if (channel != null && channel.getPublishInterval() != null) {
            return channel.getPublishInterval();
        }
        return settings.publishInterval();
    }

    private static boolean isDue(Video video, Duration interval, Instant now) {
        Instant lastPublished = video.getLastPublishedAt();
        return lastPublished == null || !now.isBefore(lastPublished.plus(interval));
    }

    private static String summarise(List<ChangeLogEntry> applied) {
        String joined = applied.stream()
                .map(ChangeLogEntry::getIssueSummary)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining("; "));
        if (joined.isBlank()) {
            joined = applied.size() + " change(s) applied.";
        }
        return joined.length() > 1000 ? joined.substring(0, 999) + "…" : joined;
    }
}
