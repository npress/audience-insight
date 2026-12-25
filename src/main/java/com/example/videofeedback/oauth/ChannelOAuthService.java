package com.example.videofeedback.oauth;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.ChannelOAuthConnection;
import com.example.videofeedback.repository.ChannelOAuthConnectionRepository;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Connects each application channel to a platform account. The only persisted credential is an
 * AES-GCM encrypted refresh token; access tokens are short-lived and held in memory only.
 */
@Service
public class ChannelOAuthService {

    private final ChannelRepository channels;
    private final ChannelOAuthConnectionRepository connections;
    private final OAuthProviderRegistry providers;
    private final OAuthTokenCipher cipher;
    private final OAuthStateStore states;
    private final AppProperties properties;
    private final Clock clock;
    private final Map<String, OAuthAccessToken> accessTokens = new ConcurrentHashMap<>();

    public ChannelOAuthService(ChannelRepository channels,
                               ChannelOAuthConnectionRepository connections,
                               OAuthProviderRegistry providers, OAuthTokenCipher cipher,
                               OAuthStateStore states, AppProperties properties, Clock clock) {
        this.channels = channels;
        this.connections = connections;
        this.providers = providers;
        this.cipher = cipher;
        this.states = states;
        this.properties = properties;
        this.clock = clock;
    }

    public OAuthAuthorization authorize(String channelId, String providerId) {
        Channel channel = requireChannel(channelId);
        OAuthProvider provider = providers.require(providerId);
        if (!provider.supports(channel.getWebsite())) {
            throw new OAuthException("Channel " + channelId + " is not a " + providerId
                    + " channel");
        }
        if (!cipher.isConfigured()) {
            throw new IllegalStateException("OAuth token encryption is not configured. Set "
                    + "APP_OAUTH_ENCRYPTION_KEY to a base64-encoded 32-byte key.");
        }
        Duration ttl = properties.getOauth().getStateTtl();
        OAuthStateStore.PendingAuthorization pending = states.create(channelId, providerId,
                ttl == null || ttl.isZero() || ttl.isNegative()
                        ? Duration.ofMinutes(10) : ttl);
        String url = provider.authorizationUrl(pending.state());
        return new OAuthAuthorization(url, pending.state(), pending.expiresAt());
    }

    @Transactional
    public OAuthConnectionStatus callback(String providerId, String code, String state) {
        OAuthProvider provider = providers.require(providerId);
        OAuthStateStore.PendingAuthorization pending = states.consume(state, providerId);
        Channel channel = requireChannel(pending.channelId());
        if (!provider.supports(channel.getWebsite())) {
            throw new OAuthException("Channel " + channel.getId() + " is not a " + providerId
                    + " channel");
        }
        if (code == null || code.isBlank()) {
            throw new OAuthException("OAuth authorization code is missing");
        }
        String refreshToken = provider.exchangeCode(code);
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new OAuthException("The OAuth provider did not return a refresh token");
        }
        Instant now = clock.instant();
        String encrypted = cipher.encrypt(refreshToken);
        ChannelOAuthConnection connection = connections
                .findByChannelIdAndProvider(channel.getId(), providerId)
                .orElseGet(() -> new ChannelOAuthConnection(channel.getId(), providerId,
                        encrypted, now));
        connection.replaceRefreshToken(encrypted, now);
        connections.save(connection);
        accessTokens.remove(cacheKey(channel.getId(), providerId));
        return new OAuthConnectionStatus(channel.getId(), providerId, true,
                connection.getConnectedAt());
    }

    public OAuthConnectionStatus status(String channelId, String providerId) {
        Channel channel = requireChannel(channelId);
        OAuthProvider provider = providers.require(providerId);
        if (!provider.supports(channel.getWebsite())) {
            throw new OAuthException("Channel " + channelId + " is not a " + providerId
                    + " channel");
        }
        return connections.findByChannelIdAndProvider(channelId, providerId)
                .map(connection -> new OAuthConnectionStatus(channelId, providerId, true,
                        connection.getConnectedAt()))
                .orElseGet(() -> new OAuthConnectionStatus(channelId, providerId, false, null));
    }

    public List<OAuthConnectionStatus> statuses(String channelId) {
        Channel channel = requireChannel(channelId);
        List<OAuthConnectionStatus> statuses = new ArrayList<>();
        for (OAuthProvider provider : providers.all()) {
            if (provider.supports(channel.getWebsite())) {
                statuses.add(status(channelId, provider.id()));
            }
        }
        return statuses;
    }

    @Transactional
    public void disconnect(String channelId, String providerId) {
        Channel channel = requireChannel(channelId);
        OAuthProvider provider = providers.require(providerId);
        if (!provider.supports(channel.getWebsite())) {
            throw new OAuthException("Channel " + channelId + " is not a " + providerId
                    + " channel");
        }
        connections.deleteByChannelIdAndProvider(channelId, providerId);
        accessTokens.remove(cacheKey(channelId, providerId));
    }

    /** Resolves the token for a credential-free account key at action execution time. */
    public String accessToken(AccountKey accountKey) {
        if (accountKey == null || !accountKey.hasChannel()) {
            throw new OAuthException("A platform account key with a channel id is required");
        }
        return accessToken(accountKey.channelId(), accountKey.providerId());
    }

    /** Returns a short-lived access token for a channel, refreshing it when the cache expires. */
    public String accessToken(String channelId, String providerId) {
        if (channelId == null || channelId.isBlank()) {
            throw new OAuthException("A channel id is required to publish through " + providerId);
        }
        Channel channel = requireChannel(channelId);
        OAuthProvider provider = providers.require(providerId);
        if (!provider.supports(channel.getWebsite())) {
            throw new OAuthException("Channel " + channelId + " is not a " + providerId
                    + " channel");
        }
        String key = cacheKey(channelId, providerId);
        OAuthAccessToken cached = accessTokens.get(key);
        if (cached != null && cached.expiresAt().isAfter(clock.instant().plusSeconds(30))) {
            return cached.value();
        }
        ChannelOAuthConnection connection = connections
                .findByChannelIdAndProvider(channelId, providerId)
                .orElseThrow(() -> new OAuthException("Channel " + channelId + " is not connected "
                        + "to " + providerId + ". Ask the channel owner to authorize it at "
                        + "/api/channels/" + channelId + "/oauth/" + providerId + "/authorize."));
        String refreshToken = cipher.decrypt(connection.getEncryptedRefreshToken());
        OAuthAccessToken refreshed = provider.refreshAccessToken(refreshToken);
        accessTokens.put(key, refreshed);
        return refreshed.value();
    }

    private Channel requireChannel(String channelId) {
        Channel channel = channels.findById(channelId)
                .orElseThrow(() -> new OAuthException("Channel " + channelId + " not found"));
        if (!channel.isActive()) {
            throw new OAuthException("Channel " + channelId + " is inactive");
        }
        return channel;
    }

    private static String cacheKey(String channelId, String providerId) {
        return channelId + "|" + providerId;
    }

    /** Test seam for checking that no plaintext token is exposed by status responses. */
    Optional<ChannelOAuthConnection> connection(String channelId, String providerId) {
        return connections.findByChannelIdAndProvider(channelId, providerId);
    }
}
