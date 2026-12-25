package com.example.videofeedback.ai.model;

/** A validated candidate change: the target segment, its current text and the proposed replacement. */
public record CorrectionProposal(String segmentKey, String previousNarration, String proposedNarration,
                                 String issueSummary, String justification, double confidence) {

    public boolean changesSomething() {
        return previousNarration != null && proposedNarration != null
                && !previousNarration.strip().equals(proposedNarration.strip());
    }
}
