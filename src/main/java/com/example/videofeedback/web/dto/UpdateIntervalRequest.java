package com.example.videofeedback.web.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code interval} accepts ISO-8601 ("PT4H"), shorthand ("4h", "15m") or whole seconds. */
public record UpdateIntervalRequest(@NotBlank String interval) {
}
