package com.example.videofeedback.oauth;

/** A failed OAuth authorization, state validation, or token exchange. */
public class OAuthException extends RuntimeException {

    public OAuthException(String message) {
        super(message);
    }

    public OAuthException(String message, Throwable cause) {
        super(message, cause);
    }
}
