package com.example.videofeedback.service;

import java.time.Instant;
import java.util.List;

/** Result of one publish pass for a video. */
public record PublishReport(String videoId, int fromVersion, int toVersion, int stagedConsidered,
                            int applied, int stale, boolean republished, String summary,
                            Instant publishedAt, List<String> notes) {

    public static PublishReport nothing(String videoId, int currentVersion, String reason) {
        return new PublishReport(videoId, currentVersion, currentVersion, 0, 0, 0, false,
                reason, null, List.of());
    }
}
