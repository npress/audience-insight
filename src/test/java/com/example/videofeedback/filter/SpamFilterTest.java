package com.example.videofeedback.filter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpamFilterTest {

    private final SpamFilter filter = new SpamFilter();

    @Test
    void rejectsBlankAndVeryShortComments() {
        assertThat(filter.check("   ").spam()).isTrue();
        assertThat(filter.check("ok").spam()).isTrue();
    }

    @Test
    void rejectsLinkFarmsAndObviousSpamPhrases() {
        assertThat(filter.check("buy now at https://a.example https://b.example "
                + "https://c.example https://d.example").spam()).isTrue();
        assertThat(filter.check("Subscribe to my channel and win a free giveaway").spam()).isTrue();
    }

    @Test
    void keepsAConcreteTechnicalCorrection() {
        SpamCheck check = filter.check(
                "Correction: the build command should be npm run compile, not npm run build.");

        assertThat(check.spam()).isFalse();
    }
}
