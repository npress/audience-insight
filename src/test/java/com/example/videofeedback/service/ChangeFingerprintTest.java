package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChangeFingerprintTest {

    private final ChangeFingerprint fingerprint = new ChangeFingerprint();

    @Test
    void identicalChangesWithDifferentFormattingHashTheSame() {
        String first = fingerprint.of("video-1", "code-sample",
                "Run the command npm run compile to build it.");
        String second = fingerprint.of("video-1", "CODE-SAMPLE",
                "  run the command NPM run compile, to build it!  ");

        assertThat(second).isEqualTo(first);
    }

    @Test
    void differentProposedTextHashesDifferently() {
        String first = fingerprint.of("video-1", "code-sample", "npm run compile");
        String second = fingerprint.of("video-1", "code-sample", "npm run bundle");

        assertThat(second).isNotEqualTo(first);
    }

    @Test
    void differentVideosHashDifferently() {
        String first = fingerprint.of("video-1", "code-sample", "npm run compile");
        String second = fingerprint.of("video-2", "code-sample", "npm run compile");

        assertThat(second).isNotEqualTo(first);
    }
}
