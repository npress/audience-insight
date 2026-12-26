package com.example.videofeedback.service;

/** Thrown when an entity referenced by a request does not exist. Mapped to HTTP 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
