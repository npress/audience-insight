package com.example.videofeedback.domain;

import java.util.Locale;

/**
 * Social platforms known to the application. New platforms add a value and an OAuth provider; the
 * queue and token-injection contracts stay the same.
 */
public enum SocialPlatform {

    YOUTUBE("youtube", "YouTube"),
    TIKTOK("tiktok", "TikTok"),
    INSTAGRAM("instagram", "Instagram"),
    UNKNOWN("unknown", "unknown");

    private final String providerId;
    private final String displayName;

    SocialPlatform(String providerId, String displayName) {
        this.providerId = providerId;
        this.displayName = displayName;
    }

    public String providerId() {
        return providerId;
    }

    public String displayName() {
        return displayName;
    }

    public boolean matches(String websiteOrPlatform) {
        if (websiteOrPlatform == null || websiteOrPlatform.isBlank()) {
            return false;
        }
        String value = websiteOrPlatform.toLowerCase(Locale.ROOT);
        return value.contains(providerId) || value.contains(displayName.toLowerCase(Locale.ROOT));
    }

    public static SocialPlatform fromWebsite(String website) {
        for (SocialPlatform platform : values()) {
            if (platform != UNKNOWN && platform.matches(website)) {
                return platform;
            }
        }
        return UNKNOWN;
    }

    public static SocialPlatform fromPlatform(String platform) {
        return fromWebsite(platform);
    }
}
