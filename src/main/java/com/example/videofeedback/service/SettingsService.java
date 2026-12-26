package com.example.videofeedback.service;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.AppSetting;
import com.example.videofeedback.repository.AppSettingRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runtime-editable settings. The publish and analysis cadences are stored in the database so they
 * survive restarts, and changing them takes effect immediately without a redeploy.
 */
@Service
public class SettingsService {

    public static final String PUBLISH_INTERVAL = "publish.interval";
    public static final String ANALYSIS_INTERVAL = "analysis.interval";
    public static final Duration MIN_INTERVAL = Duration.ofSeconds(1);
    public static final Duration MAX_INTERVAL = Duration.ofDays(365);

    private final AppSettingRepository settings;
    private final AppProperties properties;
    private final Clock clock;

    public SettingsService(AppSettingRepository settings, AppProperties properties, Clock clock) {
        this.settings = settings;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Duration publishInterval() {
        return read(PUBLISH_INTERVAL, properties.getPublish().getInterval());
    }

    @Transactional(readOnly = true)
    public Duration analysisInterval() {
        return read(ANALYSIS_INTERVAL, properties.getAnalysis().getInterval());
    }

    @Transactional
    public Duration updatePublishInterval(Duration interval) {
        return write(PUBLISH_INTERVAL, interval);
    }

    @Transactional
    public Duration updateAnalysisInterval(Duration interval) {
        return write(ANALYSIS_INTERVAL, interval);
    }

    private Duration read(String key, Duration fallback) {
        return settings.findById(key)
                .map(AppSetting::getValue)
                .map(value -> {
                    try {
                        return Duration.parse(value);
                    } catch (RuntimeException e) {
                        return fallback;
                    }
                })
                .orElse(fallback);
    }

    private Duration write(String key, Duration interval) {
        validate(interval);
        settings.save(new AppSetting(key, interval.toString(), clock.instant()));
        return interval;
    }

    public static void validate(Duration interval) {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("interval must be positive");
        }
        if (interval.compareTo(MIN_INTERVAL) < 0) {
            throw new IllegalArgumentException("interval must be at least " + MIN_INTERVAL);
        }
        if (interval.compareTo(MAX_INTERVAL) > 0) {
            throw new IllegalArgumentException("interval must be at most " + MAX_INTERVAL);
        }
    }
}
