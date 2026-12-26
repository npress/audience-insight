package com.example.videofeedback.service;

import java.time.Instant;
import java.util.List;

/** Result of one analysis pass over a video's pending comments. */
public record AnalysisReport(String videoId, String runId, int evaluated, int subjective,
                             int notActionable, int duplicate, int inaccurate, int uncertain,
                             int staged, int failed, int videoVersion, Instant startedAt,
                             Instant finishedAt, List<String> notes) {

    public boolean stagedChanges() {
        return staged > 0;
    }
}
