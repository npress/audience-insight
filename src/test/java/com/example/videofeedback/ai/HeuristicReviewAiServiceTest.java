package com.example.videofeedback.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.domain.AccuracyVerdict;
import com.example.videofeedback.domain.TriageType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HeuristicReviewAiServiceTest {

    private final HeuristicReviewAiService ai = new HeuristicReviewAiService();

    private final VideoContext video = new VideoContext("video-1", "Benchmark", 1, List.of(
            new VideoContext.SegmentView("intro", "Intro", "This is an intro about Postgres 15."),
            new VideoContext.SegmentView("code-sample", "Build",
                    "Run the command npm run build to compile the project.")));

    @Test
    void filtersSubjectiveComments() {
        var classification = ai.classify(video, comment("Absolutely love this video, best channel ever!"));

        assertThat(classification.type()).isEqualTo(TriageType.SUBJECTIVE);
    }

    @Test
    void keepsTechnicalCorrectionsEvenWithSomePraise() {
        var classification = ai.classify(video,
                comment("Correction: npm run build -> npm run compile. Everything else is great."));

        assertThat(classification.type()).isEqualTo(TriageType.TECHNICAL);
        assertThat(classification.confidence()).isGreaterThan(0.5);
    }

    @Test
    void extractsArrowCorrectionAgainstTheMatchingSegment() {
        CorrectionExtraction extraction = ai.extractCorrection(video,
                comment("Correction: npm run build -> npm run compile"));

        assertThat(extraction.actionable()).isTrue();
        assertThat(extraction.segmentKey()).isEqualTo("code-sample");
        assertThat(extraction.proposedNarration())
                .contains("npm run compile")
                .doesNotContain("npm run build");
    }

    @Test
    void refusesVagueComments() {
        CorrectionExtraction extraction = ai.extractCorrection(video,
                comment("Something about this feels off, maybe check it."));

        assertThat(extraction.actionable()).isFalse();
    }

    @Test
    void refusesACorrectionWhoseOldValueIsNotInTheSegment() {
        CorrectionExtraction extraction = ai.extractCorrection(video,
                comment("Correction: cargo build -> cargo check"));

        assertThat(extraction.actionable()).isFalse();
    }

    @Test
    void acceptsAnApplicableCorrectionAsAccurate() {
        var proposal = new CorrectionProposal("code-sample",
                "Run the command npm run build to compile the project.",
                "Run the command npm run compile to compile the project.",
                "wrong build command", "rule-based", 0.7);

        assertThat(ai.assessAccuracy(video, proposal).verdict()).isEqualTo(AccuracyVerdict.ACCURATE);
    }

    @Test
    void reportsProviderName() {
        assertThat(ai.providerName()).isEqualTo("heuristic-offline");
    }

    private static SocialCommentView comment(String text) {
        return new SocialCommentView("YouTube", "comment-1", "viewer", text, Instant.EPOCH);
    }
}
