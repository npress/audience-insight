package com.example.videofeedback.config;

/** Which reviewer implementation should be used. AUTO falls back to the offline heuristic reviewer. */
public enum AiProvider {
    AUTO,
    OPENAI,
    HEURISTIC
}
