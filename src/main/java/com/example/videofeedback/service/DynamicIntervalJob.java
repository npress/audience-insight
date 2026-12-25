package com.example.videofeedback.service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;

/**
 * A fixed-delay job whose interval can be changed at runtime. Rescheduling cancels the pending run
 * and starts a fresh fixed-delay schedule with the new period, without restarting the application.
 */
public class DynamicIntervalJob {

    private static final Logger log = LoggerFactory.getLogger(DynamicIntervalJob.class);

    private final String name;
    private final TaskScheduler scheduler;
    private final Runnable task;
    private final Object monitor = new Object();

    private volatile Duration interval;
    private volatile Instant lastRunAt;
    private ScheduledFuture<?> future;

    public DynamicIntervalJob(String name, TaskScheduler scheduler, Runnable task, Duration interval) {
        this.name = name;
        this.scheduler = scheduler;
        this.task = task;
        this.interval = interval;
    }

    public void start() {
        synchronized (monitor) {
            if (future != null) {
                return;
            }
            scheduleLocked();
            log.info("Job '{}' started with a {} interval", name, interval);
        }
    }

    public void reschedule(Duration newInterval) {
        synchronized (monitor) {
            this.interval = newInterval;
            if (future != null) {
                future.cancel(false);
                future = null;
                scheduleLocked();
            }
            log.info("Job '{}' rescheduled to a {} interval", name, newInterval);
        }
    }

    public void stop() {
        synchronized (monitor) {
            if (future != null) {
                future.cancel(false);
                future = null;
            }
        }
    }

    public String name() {
        return name;
    }

    public Duration interval() {
        return interval;
    }

    public Instant lastRunAt() {
        return lastRunAt;
    }

    public boolean isRunning() {
        synchronized (monitor) {
            return future != null;
        }
    }

    private void scheduleLocked() {
        future = scheduler.scheduleWithFixedDelay(this::runSafely, Instant.now().plus(interval), interval);
    }

    private void runSafely() {
        lastRunAt = Instant.now();
        try {
            task.run();
        } catch (Throwable failure) {
            log.error("Job '{}' failed", name, failure);
        }
    }
}
