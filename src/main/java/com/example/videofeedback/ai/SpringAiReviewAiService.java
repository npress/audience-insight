package com.example.videofeedback.ai;

import com.example.videofeedback.ai.model.AccuracyAssessment;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import org.springframework.ai.chat.client.ChatClient;

/**
 * LLM-backed reviewer built on Spring AI. Each decision is a structured-output call: the prompt's
 * system message carries the policy, the user message carries the last published version and the
 * comment, and the answer is mapped straight onto a record.
 */
public class SpringAiReviewAiService implements ReviewAiService {

    private final ChatClient chatClient;
    private final PromptLibrary prompts;

    public SpringAiReviewAiService(ChatClient chatClient, PromptLibrary prompts) {
        this.chatClient = chatClient;
        this.prompts = prompts;
    }

    @Override
    public String providerName() {
        return "spring-ai-openai";
    }

    @Override
    public CommentClassification classify(VideoContext video, SocialCommentView comment) {
        PromptLibrary.PromptPair prompt = prompts.triage(video, comment);
        CommentClassification result = chatClient.prompt()
                .system(prompt.system())
                .user(prompt.user())
                .call()
                .entity(CommentClassification.class);
        if (result == null || result.type() == null) {
            return CommentClassification.subjective("The model returned no usable classification.");
        }
        return new CommentClassification(result.type(), clamp(result.confidence()), result.rationale());
    }

    @Override
    public CorrectionExtraction extractCorrection(VideoContext video, SocialCommentView comment) {
        PromptLibrary.PromptPair prompt = prompts.extract(video, comment);
        CorrectionExtraction result = chatClient.prompt()
                .system(prompt.system())
                .user(prompt.user())
                .call()
                .entity(CorrectionExtraction.class);
        if (result == null) {
            return CorrectionExtraction.notActionable("The model returned no extraction.");
        }
        if (!result.actionable()) {
            return new CorrectionExtraction(false, null, null,
                    result.issueSummary(), result.justification(), clamp(result.confidence()));
        }
        return new CorrectionExtraction(true, trimToNull(result.segmentKey()),
                trimToNull(result.proposedNarration()), result.issueSummary(),
                result.justification(), clamp(result.confidence()));
    }

    @Override
    public AccuracyAssessment assessAccuracy(VideoContext video, CorrectionProposal proposal) {
        PromptLibrary.PromptPair prompt = prompts.accuracy(video, proposal);
        AccuracyAssessment result = chatClient.prompt()
                .system(prompt.system())
                .user(prompt.user())
                .call()
                .entity(AccuracyAssessment.class);
        if (result == null || result.verdict() == null) {
            return AccuracyAssessment.uncertain("The model returned no usable verdict.");
        }
        return new AccuracyAssessment(result.verdict(), clamp(result.confidence()), result.rationale());
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
