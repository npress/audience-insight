package com.example.videofeedback.oauth;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * One-time OAuth state values with a short TTL. State is intentionally in memory: a restart
 * invalidates an in-flight authorization rather than leaving a reusable value behind.
 */
@Component
public class OAuthStateStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, PendingAuthorization> pending = new ConcurrentHashMap<>();
    private final Clock clock;

    public OAuthStateStore(Clock clock) {
        this.clock = clock;
    }

    public PendingAuthorization create(String channelId, String provider, Duration ttl) {
        Instant now = clock.instant();
        pending.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        PendingAuthorization authorization = new PendingAuthorization(state, channelId, provider,
                now.plus(ttl));
        pending.put(state, authorization);
        return authorization;
    }

    public PendingAuthorization consume(String state, String provider) {
        if (state == null || state.isBlank()) {
            throw new OAuthException("OAuth state is missing");
        }
        PendingAuthorization authorization = pending.get(state);
        if (authorization == null || !authorization.expiresAt().isAfter(clock.instant())) {
            pending.remove(state);
            throw new OAuthException("OAuth state is invalid or expired");
        }
        if (!authorization.provider().equals(provider)) {
            throw new OAuthException("OAuth state was issued for a different provider");
        }
        if (!pending.remove(state, authorization)) {
            throw new OAuthException("OAuth state is invalid or expired");
        }
        return authorization;
    }

    public record PendingAuthorization(String state, String channelId, String provider,
                                       Instant expiresAt) {
    }
}
