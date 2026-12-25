package com.example.videofeedback.oauth;

import java.time.Instant;

/** Short-lived access token held only in memory. */
public record OAuthAccessToken(String value, Instant expiresAt) {

    @Override
    public String toString() {
        return "OAuthAccessToken[value=***, expiresAt=" + expiresAt + "]";
    }
}
