package com.example.videofeedback.service;

import java.time.Instant;

/** Comment data accepted by the ingestion service, independent of any transport. */
public record IngestComment(String commentId, String channelId, String author, String text,
                            Instant postedAt) {
}
