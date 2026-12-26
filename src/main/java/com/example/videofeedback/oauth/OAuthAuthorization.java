package com.example.videofeedback.oauth;

import java.time.Instant;

/** Returned by the authorization endpoint. It contains no user credentials. */
public record OAuthAuthorization(String authorizationUrl, String state, Instant expiresAt) {
}
