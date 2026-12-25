package com.example.videofeedback.filter;

/** Decision produced before a comment is allowed onto the action queue. */
public record CommentFilterResult(boolean actionable, String outcome, String reason,
                                  String segmentKey, String proposedNarration, double confidence) {

    public static CommentFilterResult actionable(String segmentKey, String proposedNarration,
                                                 double confidence) {
        return new CommentFilterResult(true, "ACTIONABLE", null, segmentKey, proposedNarration,
                confidence);
    }

    public static CommentFilterResult filtered(String outcome, String reason) {
        return new CommentFilterResult(false, outcome, reason, null, null, 0.0);
    }
}
