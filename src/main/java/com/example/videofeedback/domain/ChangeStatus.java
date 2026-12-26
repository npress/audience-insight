package com.example.videofeedback.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of a single change derived from a viewer comment. Every decision is recorded so the
 * change log doubles as the audit trail and as the second layer of de-duplication.
 */
public enum ChangeStatus {
    /** Validated against the last published version and waiting for the next publish window. */
    STAGED,
    /** Written into the video and republished in a specific version. */
    APPLIED,
    /** Comment was filtered out as opinion / emotion / engagement bait. */
    REJECTED_SUBJECTIVE,
    /** Technical comment, but it did not contain a concrete correction we can apply. */
    REJECTED_NOT_ACTIONABLE,
    /** Fact-check said the proposed correction is wrong. */
    REJECTED_INACCURATE,
    /** Fact-check could not confirm the correction. */
    REJECTED_UNCERTAIN,
    /** The same change was already seen for this video (de-duplicated by change hash). */
    REJECTED_DUPLICATE,
    /** The segment changed before publishing, so the change must be re-evaluated. */
    REJECTED_STALE,
    /** Publishing failed; the change stays staged for the next window. */
    FAILED;

    /**
     * Statuses that mean "this exact change has already been dealt with". A STALE change is
     * deliberately excluded: the video moved on, so the same correction may need re-evaluation.
     * REJECTED_DUPLICATE is also excluded so a third identical comment points at the original
     * decision rather than at another duplicate.
     */
    public static final Set<ChangeStatus> DEDUP_BLOCKING = EnumSet.of(
            STAGED, APPLIED, REJECTED_INACCURATE, REJECTED_UNCERTAIN);

    public boolean isRejected() {
        return name().startsWith("REJECTED_");
    }
}
