package com.example.videofeedback.web.dto;

import java.time.Duration;
import java.time.Instant;

/**
 * Runtime configuration. {@code publishInterval} is the global default; {@code publishTickInterval}
 * is how often the scheduler checks for due videos (the smallest of the global and per-channel
 * cadences).
 */
public record ConfigResponse(String aiProvider, boolean analysisEnabled, Duration analysisInterval,
                             Instant analysisLastRunAt, boolean publishEnabled,
                             Duration publishInterval, Duration publishTickInterval,
                             Instant publishLastRunAt) {
}
