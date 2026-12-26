package com.example.videofeedback.service;

/** Thrown when the external publisher rejects a republish. Mapped to HTTP 502. */
public class PublishingFailedException extends RuntimeException {

    public PublishingFailedException(String message) {
        super(message);
    }

    public PublishingFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
