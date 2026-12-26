package com.example.videofeedback.ai;

import com.example.videofeedback.ai.model.AccuracyAssessment;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;

/**
 * The three AI decisions the pipeline depends on. Implementations may call an LLM (Spring AI) or use
 * deterministic rules when running offline.
 */
public interface ReviewAiService {

    String providerName();

    /** Filters subjective comments out and keeps only checkable technical claims. */
    CommentClassification classify(VideoContext video, SocialCommentView comment);

    /** Turns a technical comment into a concrete, full-narration correction for one segment. */
    CorrectionExtraction extractCorrection(VideoContext video, SocialCommentView comment);

    /** Verifies the proposed correction against the last published version of the video. */
    AccuracyAssessment assessAccuracy(VideoContext video, CorrectionProposal proposal);
}
