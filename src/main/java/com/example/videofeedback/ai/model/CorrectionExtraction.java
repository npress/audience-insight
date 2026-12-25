package com.example.videofeedback.ai.model;

/**
 * What the reviewer wants to change. {@code proposedNarration} is the full replacement text for the
 * target segment; the previous text is taken from the video snapshot by the caller, never trusted
 * from the model.
 */
public record CorrectionExtraction(boolean actionable, String segmentKey, String proposedNarration,
                                   String issueSummary, String justification, double confidence) {

    public static CorrectionExtraction notActionable(String reason) {
        return new CorrectionExtraction(false, null, null, null, reason, 0.0);
    }
}
