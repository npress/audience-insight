package com.example.videofeedback.web.dto;

import java.time.Instant;

public record CommentResponse(Long id, String commentId, String platform, String channelId,
                              String author, String text, String status, String outcome,
                              int analyzedAtVersion, Instant postedAt, Instant ingestedAt,
                              Instant analyzedAt) {
}
