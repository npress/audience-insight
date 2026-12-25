package com.example.videofeedback.oauth.youtube;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.oauth.OAuthAccessToken;
import com.example.videofeedback.oauth.OAuthException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class YouTubeOAuthProviderTest {

    private final AtomicReference<String> form = new AtomicReference<>();
    private volatile boolean returnRefreshToken = true;
    private HttpServer server;
    private YouTubeOAuthProvider provider;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/token", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
            form.set(body);
            if (body.contains("grant_type=authorization_code")) {
                respond(exchange, 200, returnRefreshToken
                        ? "{\"refresh_token\":\"refresh-1\"}"
                        : "{\"error\":\"denied\"}");
            } else {
                respond(exchange, 200,
                        "{\"access_token\":\"access-1\",\"expires_in\":3600}");
            }
        });
        server.start();

        AppProperties properties = new AppProperties();
        AppProperties.OAuth.Youtube settings = properties.getOauth().getYoutube();
        settings.setClientId("client");
        settings.setClientSecret("secret");
        settings.setRedirectUri("http://localhost:8080/api/oauth/youtube/callback");
        settings.setAuthorizationUri("https://accounts.google.com/o/oauth2/v2/auth");
        settings.setTokenUri("http://localhost:" + server.getAddress().getPort() + "/token");
        settings.setScopes(List.of("https://www.googleapis.com/auth/youtube.force-ssl"));
        provider = new YouTubeOAuthProvider(properties,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void buildsAnOfflineConsentAuthorizationUrl() {
        String url = provider.authorizationUrl("state-1");

        assertThat(url).contains("client_id=client")
                .contains("response_type=code")
                .contains("access_type=offline")
                .contains("prompt=consent")
                .contains("state=state-1")
                .contains("youtube.force-ssl");
    }

    @Test
    void exchangesAnAuthorizationCodeForARefreshToken() {
        assertThat(provider.exchangeCode("code-1")).isEqualTo("refresh-1");
        assertThat(form.get()).contains("grant_type=authorization_code")
                .contains("client_id=client")
                .contains("code=code-1");
    }

    @Test
    void refreshesAnAccessToken() {
        OAuthAccessToken token = provider.refreshAccessToken("refresh-1");

        assertThat(token.value()).isEqualTo("access-1");
        assertThat(token.expiresAt()).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(form.get()).contains("grant_type=refresh_token")
                .contains("refresh_token=refresh-1");
    }

    @Test
    void rejectsAResponseWithoutARefreshToken() {
        returnRefreshToken = false;

        assertThatThrownBy(() -> provider.exchangeCode("code-1"))
                .isInstanceOf(OAuthException.class)
                .hasMessageContaining("refresh token");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
