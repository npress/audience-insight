package com.example.videofeedback.ai.model;

import java.time.Instant;

/** Platform-agnostic view of a comment, kept free of persistence concerns. */
public record SocialCommentView(String platform, String commentId, String author, String text,
                                Instant postedAt) {
}
