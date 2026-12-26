package com.example.videofeedback.web.dto;

import java.time.Instant;

public record VersionResponse(int versionNumber, Instant publishedAt, String summary,
                              int appliedChangeCount, String publisherReceipt) {
}
