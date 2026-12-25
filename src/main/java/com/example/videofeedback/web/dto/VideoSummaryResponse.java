package com.example.videofeedback.web.dto;

import java.time.Instant;

public record VideoSummaryResponse(String id, String title, String platform, String externalId,
                                   String channelId, int currentVersion, Instant lastPublishedAt,
                                   int segmentCount) {
}
