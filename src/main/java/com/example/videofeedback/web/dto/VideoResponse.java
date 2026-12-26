package com.example.videofeedback.web.dto;

import java.time.Instant;
import java.util.List;

public record VideoResponse(String id, String title, String platform, String externalId,
                            String channelId, String channelWebsite, String channelName,
                            int currentVersion, Instant lastPublishedAt, Instant createdAt,
                            Instant updatedAt, List<SegmentResponse> segments) {
}
