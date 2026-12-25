package com.example.videofeedback.domain;

/** Outcome of the first AI pass: is the comment subjective or does it make a checkable technical claim? */
public enum TriageType {
    SUBJECTIVE,
    TECHNICAL
}
