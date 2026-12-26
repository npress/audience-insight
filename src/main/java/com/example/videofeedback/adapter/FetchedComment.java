package com.example.videofeedback.adapter;

import java.time.Instant;

/** One comment as returned by a platform adapter, before it is matched to a video. */
public record FetchedComment(String videoExternalId, String commentId, String author, String text,
                             Instant postedAt) {
}
