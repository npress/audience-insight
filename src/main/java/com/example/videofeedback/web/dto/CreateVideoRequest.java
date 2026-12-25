package com.example.videofeedback.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateVideoRequest(
        @NotBlank @Size(max = 300) String title,
        @Size(max = 60) String platform,
        @Size(max = 200) String externalId,
        String channelId,
        @NotEmpty List<@Valid SegmentRequest> segments) {
}
