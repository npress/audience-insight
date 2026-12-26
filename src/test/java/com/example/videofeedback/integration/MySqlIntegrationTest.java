package com.example.videofeedback.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.service.AnalysisReport;
import com.example.videofeedback.service.ChannelService;
import com.example.videofeedback.service.CommentAnalysisService;
import com.example.videofeedback.service.CommentIngestionService;
import com.example.videofeedback.service.IngestComment;
import com.example.videofeedback.service.IngestResult;
import com.example.videofeedback.service.PublishReport;
import com.example.videofeedback.service.PublishService;
import com.example.videofeedback.service.SettingsService;
import com.example.videofeedback.service.VideoService;
import com.example.videofeedback.web.dto.ChangeResponse;
import com.example.videofeedback.web.dto.CreateVideoRequest;
import com.example.videofeedback.web.dto.SegmentRequest;
import com.example.videofeedback.web.dto.VideoResponse;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.analysis.enabled=false",
        "app.publish.enabled=false",
        "app.ai.provider=heuristic",
        "app.queues.enabled=false",
        "app.demo.seed=false",
        "app.security.enabled=true",
        "app.security.username=test",
        "app.security.password=test",
        "app.oauth.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.oauth.youtube.client-id=test-client",
        "app.oauth.youtube.client-secret=test-secret",
        "app.oauth.youtube.redirect-uri=http://localhost:8080/api/oauth/youtube/callback",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class MySqlIntegrationTest {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer(DockerImageName.parse("mysql:9.7.4.1"))
            .withDatabaseName("video_feedback")
            .withUsername("video_feedback")
            .withPassword("video_feedback");

    @DynamicPropertySource
    static void mysqlProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = new JsonMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private ChannelService channels;

    @Autowired
    private VideoService videos;

    @Autowired
    private CommentIngestionService ingestion;

    @Autowired
    private CommentAnalysisService analysis;

    @Autowired
    private PublishService publish;

    @Autowired
    private SettingsService settings;

    @BeforeEach
    void resetGlobalCadence() {
        settings.updatePublishInterval(Duration.ofHours(4));
    }

    @Test
    void pipelineFiltersSubjectiveCommentsDeduplicatesAndFixesTheTextInMySql() {
        Channel channel = channels.add("YouTube", "MySQL pipeline " + UUID.randomUUID());
        VideoResponse video = videos.create(new CreateVideoRequest(
                "MySQL pipeline video", "YouTube", "ext-" + UUID.randomUUID(), channel.getId(),
                List.of(
                        new SegmentRequest("intro", "Intro", "This is an intro about Postgres 15."),
                        new SegmentRequest("code-sample", "Build",
                                "Run the command npm run build to compile the project."))));

        ingest(video.id(), channel.getId(), "mysql-subjective",
                "Absolutely love this video, best channel ever!");
        ingest(video.id(), channel.getId(), "mysql-technical",
                "Correction: npm run build -> npm run compile. Everything else is great.");
        ingest(video.id(), channel.getId(), "mysql-duplicate",
                "The build step is wrong: npm run build -> npm run compile");
        ingest(video.id(), channel.getId(), "mysql-question",
                "Is the version 2.3 or 2.4? Not sure.");

        AnalysisReport report = analysis.analyzeVideo(video.id());

        assertThat(report.evaluated()).isEqualTo(4);
        assertThat(report.subjective()).isEqualTo(1);
        assertThat(report.notActionable()).isEqualTo(1);
        assertThat(report.duplicate()).isEqualTo(1);
        assertThat(report.staged()).isEqualTo(1);
        assertThat(report.failed()).isZero();
        assertThat(videos.changeLog(video.id())).extracting(ChangeResponse::status)
                .containsExactlyInAnyOrder("REJECTED_SUBJECTIVE", "REJECTED_NOT_ACTIONABLE",
                        "REJECTED_DUPLICATE", "STAGED");

        // Comment-level de-duplication survives the round trip through MySQL.
        assertThat(ingestion.ingest(video.id(), new IngestComment("mysql-technical",
                channel.getId(), "viewer", "changed text", Instant.EPOCH)))
                .isEqualTo(IngestResult.ALREADY_KNOWN);

        PublishReport published = publish.publishVideo(video.id());

        assertThat(published.republished()).isTrue();
        assertThat(published.applied()).isEqualTo(1);
        assertThat(published.toVersion()).isEqualTo(1);

        VideoResponse updated = videos.get(video.id());
        assertThat(updated.currentVersion()).isEqualTo(1);
        assertThat(updated.lastPublishedAt()).isNotNull();
        assertThat(updated.segments())
                .filteredOn(segment -> segment.segmentKey().equals("code-sample"))
                .singleElement()
                .satisfies(segment -> assertThat(segment.narration())
                        .isEqualTo("Run the command npm run compile to compile the project."));

        assertThat(videos.versions(video.id())).singleElement().satisfies(version -> {
            assertThat(version.versionNumber()).isEqualTo(1);
            assertThat(version.appliedChangeCount()).isEqualTo(1);
            assertThat(version.publisherReceipt()).isNotBlank();
        });

        assertThat(publish.publishVideo(video.id()).republished()).isFalse();
    }

    @Test
    void longNarrationIsStoredInMySqlWithoutTruncation() {
        Channel channel = channels.add("YouTube", "MySQL long text " + UUID.randomUUID());
        String narration = "Long technical narration. ".repeat(200);
        VideoResponse video = videos.create(new CreateVideoRequest(
                "Long narration video", "YouTube", "ext-" + UUID.randomUUID(), channel.getId(),
                List.of(new SegmentRequest("long", "Long", narration))));

        assertThat(videos.get(video.id()).segments()).singleElement().satisfies(segment ->
                assertThat(segment.narration()).isEqualTo(narration.strip()));
    }

    @Test
    void channelSpecificCadenceIsPersistedInMySql() {
        Channel channel = channels.add("YouTube", "MySQL cadence " + UUID.randomUUID(),
                Duration.ofMinutes(45));

        Channel loaded = channels.get(channel.getId());
        assertThat(loaded.getPublishInterval()).isEqualTo(Duration.ofMinutes(45));
        assertThat(channels.effectivePublishInterval(loaded)).isEqualTo(Duration.ofMinutes(45));

        channels.clearPublishInterval(channel.getId());

        assertThat(channels.get(channel.getId()).getPublishInterval()).isNull();
        assertThat(channels.effectivePublishInterval(channels.get(channel.getId())))
                .isEqualTo(Duration.ofHours(4));
    }

    @Test
    void httpApiRunsTheWholeLoopAgainstMySql() throws Exception {
        String channelId = createChannel("YouTube", "MySQL HTTP " + UUID.randomUUID(), null);

        String videoBody = mapper.writeValueAsString(Map.of(
                "title", "HTTP MySQL video",
                "platform", "YouTube",
                "externalId", "http-" + UUID.randomUUID(),
                "channelId", channelId,
                "segments", List.of(Map.of(
                        "segmentKey", "code-sample",
                        "heading", "Build",
                        "narration", "Run the command npm run build to compile the project."))));

        HttpResponse<String> createdVideo = send("POST", "/api/videos", videoBody);
        assertThat(createdVideo.statusCode()).isEqualTo(201);
        String videoId = json(createdVideo).get("id").asText();

        String commentBody = mapper.writeValueAsString(Map.of(
                "commentId", "http-comment-" + UUID.randomUUID(),
                "author", "viewer",
                "text", "Correction: npm run build -> npm run compile"));
        HttpResponse<String> first = send("POST", "/api/videos/" + videoId + "/comments", commentBody);
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(json(first).get("status").asText()).isEqualTo("INGESTED");
        assertThat(send("POST", "/api/videos/" + videoId + "/comments", commentBody).statusCode())
                .isEqualTo(200);

        HttpResponse<String> analyzed = send("POST", "/api/videos/" + videoId + "/analyze", null);
        assertThat(analyzed.statusCode()).isEqualTo(200);
        assertThat(json(analyzed).get("staged").asInt()).isEqualTo(1);

        HttpResponse<String> published = send("POST", "/api/videos/" + videoId + "/publish", null);
        assertThat(published.statusCode()).isEqualTo(200);
        assertThat(json(published).get("republished").asBoolean()).isTrue();

        JsonNode video = json(get("/api/videos/" + videoId));
        assertThat(video.get("currentVersion").asInt()).isEqualTo(1);
        assertThat(video.get("segments").get(0).get("narration").asText())
                .isEqualTo("Run the command npm run compile to compile the project.");
    }

    @Test
    void oauthAuthorizationIsChannelSpecificAndNeverReturnsTokens() throws Exception {
        String channelId = createChannel("YouTube", "MySQL OAuth " + UUID.randomUUID(), null);

        HttpResponse<String> status = get("/api/channels/" + channelId + "/oauth/youtube");
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(json(status).get("connected").asBoolean()).isFalse();

        HttpResponse<String> authorization = get(
                "/api/channels/" + channelId + "/oauth/youtube/authorize");
        assertThat(authorization.statusCode()).isEqualTo(200);
        JsonNode body = json(authorization);
        assertThat(body.get("authorizationUrl").asText())
                .contains("accounts.google.com", "state=", "access_type=offline");
        assertThat(body.get("state").asText()).isNotBlank();
        assertThat(body.has("refreshToken")).isFalse();
        assertThat(body.has("accessToken")).isFalse();

        HttpResponse<String> invalidState = get(
                "/api/oauth/youtube/callback?state=unknown&code=code");
        assertThat(invalidState.statusCode()).isEqualTo(400);
    }

    @Test
    void oauthCallbackIsPublicButApiIsProtected() throws Exception {
        HttpRequest callback = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/api/oauth/youtube/callback?state=unknown&code=code")).GET().build();
        HttpResponse<String> callbackResponse = client.send(callback,
                HttpResponse.BodyHandlers.ofString());
        assertThat(callbackResponse.statusCode()).isEqualTo(400);

        HttpRequest api = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/channels")).GET().build();
        HttpResponse<String> apiResponse = client.send(api, HttpResponse.BodyHandlers.ofString());
        assertThat(apiResponse.statusCode()).isEqualTo(401);
    }

    @Test
    void unauthenticatedApiRequestsAreRejected() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/channels")).GET().build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void channelCadenceCanBeChangedOverHttp() throws Exception {
        JsonNode created = createChannelJson("YouTube", "MySQL HTTP cadence " + UUID.randomUUID(), null);
        String channelId = created.get("id").asText();

        assertThat(created.get("publishInterval").asText()).isEqualTo("PT4H");
        assertThat(created.get("publishIntervalSource").asText()).isEqualTo("GLOBAL");
        assertThat(created.get("notice").asText())
                .contains("4 hours", "PUT /api/channels/" + channelId + "/publish-interval");

        HttpResponse<String> updated = send("PUT", "/api/channels/" + channelId + "/publish-interval",
                mapper.writeValueAsString(Map.of("interval", "45m")));
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(json(updated).get("publishInterval").asText()).isEqualTo("PT45M");
        assertThat(json(updated).get("publishIntervalSource").asText()).isEqualTo("CHANNEL");

        HttpResponse<String> cleared = send("DELETE",
                "/api/channels/" + channelId + "/publish-interval", null);
        assertThat(cleared.statusCode()).isEqualTo(200);
        assertThat(json(cleared).get("publishInterval").asText()).isEqualTo("PT4H");
        assertThat(json(cleared).get("publishIntervalSource").asText()).isEqualTo("GLOBAL");
    }

    private void ingest(String videoId, String channelId, String commentId, String text) {
        assertThat(ingestion.ingest(videoId,
                new IngestComment(commentId, channelId, "viewer", text, Instant.EPOCH)))
                .isEqualTo(IngestResult.INGESTED);
    }

    private String createChannel(String website, String name, String publishInterval)
            throws Exception {
        return createChannelJson(website, name, publishInterval).get("id").asText();
    }

    private JsonNode createChannelJson(String website, String name, String publishInterval)
            throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("website", website);
        payload.put("name", name);
        if (publishInterval != null) {
            payload.put("publishInterval", publishInterval);
        }
        HttpResponse<String> response = send("POST", "/api/channels",
                mapper.writeValueAsString(payload));
        assertThat(response.statusCode()).isEqualTo(201);
        return json(response);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, null);
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        String credentials = Base64.getEncoder().encodeToString(
                "test:test".getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Basic " + credentials);
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode json(HttpResponse<String> response) throws Exception {
        return mapper.readTree(response.body());
    }
}
