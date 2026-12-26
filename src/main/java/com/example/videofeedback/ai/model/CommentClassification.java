package com.example.videofeedback.ai.model;

import com.example.videofeedback.domain.TriageType;

public record CommentClassification(TriageType type, double confidence, String rationale) {

    public static CommentClassification subjective(String rationale) {
        return new CommentClassification(TriageType.SUBJECTIVE, 0.0, rationale);
    }
}
