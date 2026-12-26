package com.example.videofeedback.oauth;

/** Platform-specific OAuth 2.0 adapter. Implementations never persist access tokens. */
public interface OAuthProvider {

    /** Stable id used in URLs and the connection table, for example {@code youtube}. */
    String id();

    /** Whether this provider can authorize a channel with the given website/platform value. */
    boolean supports(String website);

    /** Builds the provider's authorization URL. The state value is validated on callback. */
    String authorizationUrl(String state);

    /**
     * Exchanges a one-time authorization code for a refresh token. The provider may return an access
     * token too, but only the refresh token is returned to the caller.
     */
    String exchangeCode(String code);

    /** Exchanges a refresh token for a short-lived access token. */
    OAuthAccessToken refreshAccessToken(String refreshToken);
}
