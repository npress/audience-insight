package com.example.videofeedback.domain;

import java.util.Objects;

/**
 * Stable, credential-free identity for a social account: the platform plus the application channel
 * id. Queue messages and AI prompts carry this key, never an access or refresh token. The token is
 * resolved only when a Spring-managed publisher executes the action.
 */
public record AccountKey(SocialPlatform platform, String channelId) {

    public AccountKey {
        Objects.requireNonNull(platform, "platform is required");
        if (channelId != null && channelId.isBlank()) {
            channelId = null;
        }
    }

    public static AccountKey from(Channel channel, String fallbackPlatform) {
        if (channel == null) {
            return new AccountKey(SocialPlatform.fromPlatform(fallbackPlatform), null);
        }
        return new AccountKey(SocialPlatform.fromWebsite(channel.getWebsite()), channel.getId());
    }

    public static AccountKey from(String channelId, String websiteOrPlatform) {
        return new AccountKey(SocialPlatform.fromWebsite(websiteOrPlatform), channelId);
    }

    public String providerId() {
        return platform.providerId();
    }

    public boolean hasChannel() {
        return channelId != null;
    }
}
