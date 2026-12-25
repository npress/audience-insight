package com.example.videofeedback.adapter.youtube;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.videofeedback.adapter.PublishReceipt;
import com.example.videofeedback.adapter.PublishRequest;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.SocialPlatform;
import com.example.videofeedback.oauth.ChannelOAuthService;
import com.example.videofeedback.oauth.OAuthException;
import com.example.videofeedback.service.PublishingFailedException;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class YouTubeVideoPublisherTest {

    private final JsonMapper json = new JsonMapper();
    private final AtomicReference<String> putBody = new AtomicReference<>();
    private final AtomicReference<String> putAuthorization = new AtomicReference<>();
    private volatile int putStatus = 200;

    @Mock
    private ChannelOAuthService oauth;

    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/youtube/v3/videos", exchange -> {
            if ("GET".equals(exchange.getRequestMethod())) {
                respond(exchange, 200, """
                        {"items":[{"snippet":{"title":"Original title","categoryId":"28",
                        "tags":["java"],"defaultLanguage":"en"},
                        "status":{"privacyStatus":"unlisted","license":"youtube",
                        "embeddable":true,"publicStatsViewable":false}}]}
                        """);
            } else if ("PUT".equals(exchange.getRequestMethod())) {
                putAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                putBody.set(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
                if (putStatus >= 400) {
                    respond(exchange, putStatus, "{\"error\":{\"message\":\"forbidden\"}}");
                } else {
                    respond(exchange, 200, "{\"id\":\"yt-abc\"}");
                }
            } else {
                respond(exchange, 405, "{}");
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void updatesDescriptionAndPreservesExistingMetadata() throws Exception {
        when(oauth.accessToken(accountKey())).thenReturn("channel-token");

        PublishReceipt receipt = publisher().publish(request("yt-abc"));

        assertThat(receipt.externalRevisionId()).isEqualTo("youtube-yt-abc-v2");
        assertThat(receipt.publishedAt()).isNotNull();
        assertThat(putAuthorization.get()).isEqualTo("Bearer channel-token");

        JsonNode body = json.readTree(putBody.get());
        assertThat(body.get("id").asString()).isEqualTo("yt-abc");
        JsonNode snippet = body.get("snippet");
        assertThat(snippet.get("title").asString()).isEqualTo("Original title");
        assertThat(snippet.get("categoryId").asString()).isEqualTo("28");
        assertThat(snippet.get("tags").get(0).asString()).isEqualTo("java");
        assertThat(snippet.get("description").asString())
                .contains("Corrected script", "version 2", "npm run compile");
        assertThat(body.get("status").get("privacyStatus").asString()).isEqualTo("unlisted");
        assertThat(body.get("status").get("embeddable").asBoolean()).isTrue();
    }

    @Test
    void usesTheOAuthGrantForTheVideoChannel() {
        when(oauth.accessToken(accountKey())).thenReturn("channel-token");

        publisher().publish(request("yt-abc"));

        verify(oauth).accessToken(accountKey());
    }

    @Test
    void surfacesMissingChannelConnectionAsPublishingFailure() {
        when(oauth.accessToken(accountKey()))
                .thenThrow(new OAuthException("Channel channel-1 is not connected to youtube"));

        assertThatThrownBy(() -> publisher().publish(request("yt-abc")))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("not connected");
    }

    @Test
    void rejectsVideosWithoutAnExternalYouTubeId() {
        assertThatThrownBy(() -> publisher().publish(request(null)))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("externalId");
    }

    @Test
    void rejectsVideosWithoutAChannelId() {
        PublishRequest request = new PublishRequest("video-1", 1, "Title", "YouTube",
                new AccountKey(SocialPlatform.YOUTUBE, null), "yt-abc",
                List.of(new VideoContext.SegmentView("code", "Build", "Text.")));

        assertThatThrownBy(() -> publisher().publish(request))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("channelId");
    }

    @Test
    void rejectsPlatformsOtherThanYouTube() {
        PublishRequest request = new PublishRequest("video-1", 1, "Title", "TikTok",
                AccountKey.from("channel-1", "TikTok"), "yt-abc",
                List.of(new VideoContext.SegmentView("code", "Build", "Text.")));

        assertThatThrownBy(() -> publisher().publish(request))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("platform");
    }

    @Test
    void surfacesYouTubeApiErrors() {
        when(oauth.accessToken(accountKey())).thenReturn("channel-token");
        putStatus = 403;

        assertThatThrownBy(() -> publisher().publish(request("yt-abc")))
                .isInstanceOf(PublishingFailedException.class)
                .hasMessageContaining("403");
    }

    private YouTubeVideoPublisher publisher() {
        int port = server.getAddress().getPort();
        AppProperties.Publish.Youtube settings = new AppProperties.Publish.Youtube();
        settings.setApiBaseUrl("http://localhost:" + port + "/youtube/v3");
        return new YouTubeVideoPublisher(settings,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC), oauth);
    }

    private static AccountKey accountKey() {
        return new AccountKey(SocialPlatform.YOUTUBE, "channel-1");
    }

    private static PublishRequest request(String externalId) {
        return new PublishRequest("video-1", 2, "Title", "YouTube", accountKey(), externalId,
                List.of(new VideoContext.SegmentView("code", "Build",
                        "Run npm run compile to compile the project.")));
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
