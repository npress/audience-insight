package com.example.videofeedback.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * {@code publishInterval} is optional. Leave it empty to follow the global publish cadence; set a
 * duration ("4h", "90m", "PT2H") to override the cadence for this channel.
 */
public record CreateChannelRequest(
        @NotBlank @Size(max = 60) String website,
        @NotBlank @Size(max = 200) String name,
        String publishInterval) {
}
