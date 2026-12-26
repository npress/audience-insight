package com.example.videofeedback.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class OAuthStateStoreTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void stateIsSingleUseAndBoundToTheProvider() {
        OAuthStateStore store = new OAuthStateStore(Clock.fixed(NOW, ZoneOffset.UTC));
        OAuthStateStore.PendingAuthorization pending = store.create("channel-1", "youtube",
                Duration.ofMinutes(10));

        assertThatThrownBy(() -> store.consume(pending.state(), "google"))
                .isInstanceOf(OAuthException.class)
                .hasMessageContaining("different provider");
        assertThat(store.consume(pending.state(), "youtube").channelId()).isEqualTo("channel-1");
        assertThatThrownBy(() -> store.consume(pending.state(), "youtube"))
                .isInstanceOf(OAuthException.class)
                .hasMessageContaining("invalid");
    }

    @Test
    void expiredStateIsRejected() {
        OAuthStateStore store = new OAuthStateStore(Clock.fixed(NOW, ZoneOffset.UTC));
        OAuthStateStore.PendingAuthorization pending = store.create("channel-1", "youtube",
                Duration.ofMinutes(-1));

        assertThatThrownBy(() -> store.consume(pending.state(), "youtube"))
                .isInstanceOf(OAuthException.class)
                .hasMessageContaining("expired");
    }
}
