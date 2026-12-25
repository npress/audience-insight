package com.example.videofeedback.adapter;

import java.time.Instant;

/** The platform's acknowledgement of a republish. */
public record PublishReceipt(String externalRevisionId, Instant publishedAt) {
}
