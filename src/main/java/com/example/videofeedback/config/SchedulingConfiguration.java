package com.example.videofeedback.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * A dedicated scheduler for the video jobs. Fixed-delay tasks never overlap with themselves, and the
 * per-video lock registry guards against an analysis run racing a publish run.
 */
@Configuration
public class SchedulingConfiguration {

    @Bean(name = "videoTaskScheduler")
    public ThreadPoolTaskScheduler videoTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("video-job-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(20);
        return scheduler;
    }
}
