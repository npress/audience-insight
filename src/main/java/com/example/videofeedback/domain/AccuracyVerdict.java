package com.example.videofeedback.domain;

/** Fact-check verdict for a proposed correction against the last published version of a video. */
public enum AccuracyVerdict {
    ACCURATE,
    INACCURATE,
    UNCERTAIN
}
