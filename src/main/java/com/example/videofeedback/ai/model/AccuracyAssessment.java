package com.example.videofeedback.ai.model;

import com.example.videofeedback.domain.AccuracyVerdict;

public record AccuracyAssessment(AccuracyVerdict verdict, double confidence, String rationale) {

    public static AccuracyAssessment uncertain(String rationale) {
        return new AccuracyAssessment(AccuracyVerdict.UNCERTAIN, 0.0, rationale);
    }
}
