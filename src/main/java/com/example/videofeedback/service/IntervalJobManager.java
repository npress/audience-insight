package com.example.videofeedback.service;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.queue.QueueTopologyManager;
import com.example.videofeedback.repository.ChannelRepository;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * Owns the two background loops:
 *
 * <ul>
 *   <li>analysis: poll comments and stage validated corrections (cadence configurable);</li>
 *   <li>publish: apply staged corrections and republish (default every four hours, configurable at
 *       runtime).</li>
 * </ul>
 */
@Component
public class IntervalJobManager {

    private static final Logger log = LoggerFactory.getLogger(IntervalJobManager.class);

    private final TaskScheduler scheduler;
    private final CommentPollingService polling;
    private final CommentAnalysisService analysis;
    private final PublishService publish;
    private final SettingsService settings;
    private final ChannelRepository channels;
    private final AppProperties properties;
    private final ObjectProvider<QueueTopologyManager> queueTopology;

    private DynamicIntervalJob analysisJob;
    private DynamicIntervalJob publishJob;
    private DynamicIntervalJob queueJob;

    public IntervalJobManager(@Qualifier("videoTaskScheduler") TaskScheduler scheduler,
                              CommentPollingService polling, CommentAnalysisService analysis,
                              PublishService publish, SettingsService settings,
                              ChannelRepository channels, AppProperties properties,
                              ObjectProvider<QueueTopologyManager> queueTopology) {
        this.scheduler = scheduler;
        this.polling = polling;
        this.analysis = analysis;
        this.publish = publish;
        this.settings = settings;
        this.channels = channels;
        this.properties = properties;
        this.queueTopology = queueTopology;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (properties.getAnalysis().isEnabled()) {
            Duration interval = settings.analysisInterval();
            analysisJob = new DynamicIntervalJob("analysis", scheduler, this::runAnalysisCycle, interval);
            analysisJob.start();
            if (properties.getAnalysis().isRunOnStartup()) {
                scheduler.schedule(this::runAnalysisCycle, Instant.now());
            }
        } else {
            log.info("Analysis job is disabled");
        }

        if (properties.getPublish().isEnabled()) {
            Duration tick = effectivePublishTick();
            publishJob = new DynamicIntervalJob("publish", scheduler, this::runPublishCycle, tick);
            publishJob.start();
            log.info("Publish job tick is {} (global default {})", tick, settings.publishInterval());
            if (properties.getPublish().isRunOnStartup()) {
                scheduler.schedule(this::runPublishCycle, Instant.now());
            }
        } else {
            log.info("Publish job is disabled");
        }

        if (properties.getQueues().isEnabled() && queueTopology.getIfAvailable() != null) {
            queueJob = new DynamicIntervalJob("queue-topology", scheduler, this::runQueueCycle,
                    properties.getQueues().getRebalanceInterval());
            queueJob.start();
        } else {
            log.info("Queue topology job is disabled");
        }
    }

    /** The global default cadence for channels without their own override. */
    public Duration publishInterval() {
        return settings.publishInterval();
    }

    /** How often the publish job checks for due videos: the smallest active cadence. */
    public Duration publishTickInterval() {
        return effectivePublishTick();
    }

    public Duration analysisInterval() {
        return settings.analysisInterval();
    }

    public Instant publishLastRunAt() {
        return publishJob == null ? null : publishJob.lastRunAt();
    }

    public Instant analysisLastRunAt() {
        return analysisJob == null ? null : analysisJob.lastRunAt();
    }

    public boolean publishEnabled() {
        return properties.getPublish().isEnabled();
    }

    public boolean analysisEnabled() {
        return properties.getAnalysis().isEnabled();
    }

    /** Persists the new global cadence and reschedules the running publish job immediately. */
    public Duration updatePublishInterval(Duration interval) {
        Duration applied = settings.updatePublishInterval(interval);
        refreshPublishSchedule();
        return applied;
    }

    public Duration updateAnalysisInterval(Duration interval) {
        Duration applied = settings.updateAnalysisInterval(interval);
        if (analysisJob != null) {
            analysisJob.reschedule(applied);
        }
        return applied;
    }

    /**
     * Recomputes the publish tick after a channel or global cadence changed, so a channel with a
     * shorter interval than the global default is checked on time.
     */
    public synchronized void refreshPublishSchedule() {
        if (publishJob == null) {
            return;
        }
        Duration tick = effectivePublishTick();
        publishJob.reschedule(tick);
        log.info("Publish job tick rescheduled to {}", tick);
    }

    private Duration effectivePublishTick() {
        Duration tick = settings.publishInterval();
        for (Channel channel : channels.findByActiveTrueOrderByWebsiteAscNameAsc()) {
            Duration override = channel.getPublishInterval();
            if (override != null && override.compareTo(tick) < 0) {
                tick = override;
            }
        }
        return tick;
    }

    @PreDestroy
    public void stop() {
        if (analysisJob != null) {
            analysisJob.stop();
        }
        if (publishJob != null) {
            publishJob.stop();
        }
        if (queueJob != null) {
            queueJob.stop();
        }
    }

    private void runAnalysisCycle() {
        PollReport poll = polling.pollActiveChannels();
        if (poll.fetched() > 0) {
            log.info("Polled {} comment(s): {} new, {} duplicate(s), {} unmatched", poll.fetched(),
                    poll.ingested(), poll.duplicates(), poll.unmatched());
        }
        if (properties.getQueues().isEnabled()) {
            // The evaluation/action queue workers own analysis in this mode. Running the batch here
            // would bypass the spam and actionability gates.
            return;
        }
        List<AnalysisReport> reports = analysis.analyzeAllVideos();
        int staged = reports.stream().mapToInt(AnalysisReport::staged).sum();
        if (staged > 0) {
            log.info("Analysis staged {} change(s) across {} video(s)", staged, reports.size());
        }
    }

    private void runPublishCycle() {
        List<PublishReport> reports = publish.publishDue();
        long republished = reports.stream().filter(PublishReport::republished).count();
        if (republished > 0) {
            log.info("Republished {} video(s)", republished);
        }
    }

    private void runQueueCycle() {
        QueueTopologyManager manager = queueTopology.getIfAvailable();
        if (manager == null) {
            return;
        }
        QueueTopologyManager.QueueEvaluationReport report = manager.evaluateAll();
        if (report.promoted() > 0 || report.demoted() > 0) {
            log.info("Queue topology evaluated {} channel(s): {} promoted, {} folded back",
                    report.evaluated(), report.promoted(), report.demoted());
        }
    }
}
