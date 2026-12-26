package com.example.videofeedback.oauth;

import java.time.Instant;

/** Public connection status. The refresh token is never part of this response. */
public record OAuthConnectionStatus(String channelId, String provider, boolean connected,
                                    Instant connectedAt) {
}
