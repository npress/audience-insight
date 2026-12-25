package com.example.videofeedback.oauth;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Registry of platform OAuth adapters, keyed by their stable provider id. */
@Component
public class OAuthProviderRegistry {

    private final Map<String, OAuthProvider> providers;

    public OAuthProviderRegistry(List<OAuthProvider> providers) {
        Map<String, OAuthProvider> byId = new LinkedHashMap<>();
        for (OAuthProvider provider : providers) {
            OAuthProvider previous = byId.put(provider.id(), provider);
            if (previous != null) {
                throw new IllegalStateException("Duplicate OAuth provider id: " + provider.id());
            }
        }
        this.providers = Map.copyOf(byId);
    }

    public OAuthProvider require(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            throw new OAuthException("OAuth provider is missing");
        }
        OAuthProvider provider = providers.get(providerId);
        if (provider == null) {
            throw new OAuthException("Unsupported OAuth provider: " + providerId);
        }
        return provider;
    }

    public Collection<OAuthProvider> all() {
        return providers.values();
    }
}
