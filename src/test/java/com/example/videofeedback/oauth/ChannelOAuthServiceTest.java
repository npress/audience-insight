package com.example.videofeedback.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.ChannelOAuthConnection;
import com.example.videofeedback.repository.ChannelOAuthConnectionRepository;
import com.example.videofeedback.repository.ChannelRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChannelOAuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ChannelRepository channels;

    @Mock
    private ChannelOAuthConnectionRepository connections;

    @Mock
    private OAuthProvider provider;

    private ChannelOAuthService oauth;
    private OAuthTokenCipher cipher;
    private Channel channel;
    private final AtomicReference<ChannelOAuthConnection> saved = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) 3);
        AppProperties properties = new AppProperties();
        properties.getOauth().setEncryptionKey(Base64.getEncoder().encodeToString(key));
        properties.getOauth().setStateTtl(Duration.ofMinutes(10));
        cipher = new OAuthTokenCipher(properties.getOauth().getEncryptionKey());
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        when(provider.id()).thenReturn("youtube");
        OAuthProviderRegistry registry = new OAuthProviderRegistry(List.of(provider));
        oauth = new ChannelOAuthService(channels, connections, registry, cipher,
                new OAuthStateStore(clock), properties, clock);
        channel = new Channel("channel-1", "YouTube", "Demo", NOW);

        when(provider.supports("YouTube")).thenReturn(true);
        when(provider.authorizationUrl(anyString()))
                .thenReturn("https://accounts.google.com/o/oauth2/v2/auth?state=test");
        when(channels.findById("channel-1")).thenReturn(Optional.of(channel));
        when(connections.findByChannelIdAndProvider("channel-1", "youtube"))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        when(connections.save(any(ChannelOAuthConnection.class))).thenAnswer(invocation -> {
            ChannelOAuthConnection connection = invocation.getArgument(0);
            saved.set(connection);
            return connection;
        });
    }

    @Test
    void authorizationAndCallbackStoreOnlyAnEncryptedRefreshToken() {
        when(provider.exchangeCode("code-1")).thenReturn("refresh-secret");

        OAuthAuthorization authorization = oauth.authorize("channel-1", "youtube");
        OAuthConnectionStatus connected = oauth.callback("youtube", "code-1",
                authorization.state());

        assertThat(authorization.authorizationUrl()).contains("accounts.google.com");
        assertThat(connected.connected()).isTrue();
        assertThat(connected.provider()).isEqualTo("youtube");
        ArgumentCaptor<ChannelOAuthConnection> captor =
                ArgumentCaptor.forClass(ChannelOAuthConnection.class);
        verify(connections).save(captor.capture());
        ChannelOAuthConnection connection = captor.getValue();
        assertThat(connection.getEncryptedRefreshToken()).doesNotContain("refresh-secret");
        assertThat(cipher.decrypt(connection.getEncryptedRefreshToken()))
                .isEqualTo("refresh-secret");
        assertThat(oauth.status("channel-1", "youtube").connected()).isTrue();
    }

    @Test
    void refreshesAccessTokensFromTheChannelRefreshTokenAndCachesThem() {
        saved.set(new ChannelOAuthConnection("channel-1", "youtube",
                cipher.encrypt("refresh-secret"), NOW));
        when(provider.refreshAccessToken("refresh-secret"))
                .thenReturn(new OAuthAccessToken("access-secret", NOW.plusSeconds(3600)));

        assertThat(oauth.accessToken("channel-1", "youtube")).isEqualTo("access-secret");
        assertThat(oauth.accessToken("channel-1", "youtube")).isEqualTo("access-secret");
        verify(provider).refreshAccessToken("refresh-secret");
    }

    @Test
    void disconnectDeletesTheGrant() {
        oauth.disconnect("channel-1", "youtube");

        verify(connections).deleteByChannelIdAndProvider("channel-1", "youtube");
    }
}
