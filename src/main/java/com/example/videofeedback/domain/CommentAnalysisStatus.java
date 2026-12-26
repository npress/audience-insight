package com.example.videofeedback.domain;

/** Whether we have already run the analysis pipeline for a comment. */
public enum CommentAnalysisStatus {
    /** Ingested and waiting for the spam/actionability filter. */
    PENDING,
    /** Passed the filter and waiting for fact-checking and staging. */
    ACTIONABLE,
    /** Completed, including rejected comments. */
    ANALYZED,
    /** Rejected before the action queue as blank, spam, subjective, or non-actionable. */
    FILTERED
}
