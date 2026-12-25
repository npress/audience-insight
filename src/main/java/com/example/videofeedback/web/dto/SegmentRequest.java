package com.example.videofeedback.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SegmentRequest(
        @NotBlank @Size(max = 120) String segmentKey,
        @Size(max = 200) String heading,
        @NotBlank @Size(max = 20000) String narration) {
}
