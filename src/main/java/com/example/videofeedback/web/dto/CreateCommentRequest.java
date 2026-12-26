package com.example.videofeedback.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateCommentRequest(
        @NotBlank @Size(max = 200) String commentId,
        String channelId,
        @Size(max = 200) String author,
        @NotBlank @Size(max = 8000) String text,
        Instant postedAt) {
}
