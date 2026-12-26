package com.example.videofeedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DurationParserTest {

    @Test
    void parsesIso8601() {
        assertThat(DurationParser.parse("PT4H")).isEqualTo(Duration.ofHours(4));
        assertThat(DurationParser.parse("PT1H30M")).isEqualTo(Duration.ofMinutes(90));
    }

    @Test
    void parsesShorthand() {
        assertThat(DurationParser.parse("4h")).isEqualTo(Duration.ofHours(4));
        assertThat(DurationParser.parse("15m")).isEqualTo(Duration.ofMinutes(15));
        assertThat(DurationParser.parse("30s")).isEqualTo(Duration.ofSeconds(30));
        assertThat(DurationParser.parse("2d")).isEqualTo(Duration.ofDays(2));
        assertThat(DurationParser.parse("1w")).isEqualTo(Duration.ofDays(7));
    }

    @Test
    void parsesPlainSeconds() {
        assertThat(DurationParser.parse("90")).isEqualTo(Duration.ofSeconds(90));
    }

    @Test
    void rejectsGarbage() {
        assertThatThrownBy(() -> DurationParser.parse("soon")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DurationParser.parse(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DurationParser.parse(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DurationParser.parse("4y")).isInstanceOf(IllegalArgumentException.class);
    }
}
