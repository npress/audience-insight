package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class DynamicIntervalJobTest {

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    @AfterEach
    void tearDown() {
        scheduler.shutdown();
    }

    @Test
    void runsRepeatedlyAndStopsRunningAfterReschedule() throws Exception {
        scheduler.setPoolSize(1);
        scheduler.initialize();

        AtomicInteger runs = new AtomicInteger();
        CountDownLatch firstRuns = new CountDownLatch(2);
        DynamicIntervalJob job = new DynamicIntervalJob("test", scheduler, () -> {
            runs.incrementAndGet();
            firstRuns.countDown();
        }, Duration.ofMillis(40));

        job.start();
        assertThat(firstRuns.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(job.isRunning()).isTrue();

        job.reschedule(Duration.ofHours(1));
        assertThat(job.interval()).isEqualTo(Duration.ofHours(1));

        int afterReschedule = runs.get();
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(1))
                .untilAsserted(() -> assertThat(runs.get()).isLessThanOrEqualTo(afterReschedule + 1));

        job.stop();
        assertThat(job.isRunning()).isFalse();
    }

    @Test
    void recordsTheLastRunTime() {
        scheduler.setPoolSize(1);
        scheduler.initialize();

        CountDownLatch ran = new CountDownLatch(1);
        DynamicIntervalJob job = new DynamicIntervalJob("last-run", scheduler, ran::countDown,
                Duration.ofMillis(20));

        job.start();
        await().atMost(Duration.ofSeconds(5)).until(() -> ran.getCount() == 0);
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> assertThat(job.lastRunAt()).isNotNull());
        job.stop();
    }
}
