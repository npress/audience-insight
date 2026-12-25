package com.example.videofeedback.adapter.youtube;

import com.example.videofeedback.adapter.PublishReceipt;
import com.example.videofeedback.adapter.PublishRequest;
import com.example.videofeedback.adapter.VideoPublisher;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.oauth.ChannelOAuthService;
import com.example.videofeedback.oauth.OAuthException;
import com.example.videofeedback.service.PublishingFailedException;
import java.net.URI;
import java.time.Clock;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Publishes corrections through the YouTube Data API.
 *
 * <p>This application owns a video <em>script</em>, not the rendered media, so "republish" means
 * updating the YouTube video's description with the corrected script while preserving the title,
 * category, tags and visibility/status fields. The video must already exist on YouTube; its id is
 * {@link PublishRequest#externalId()}. Authentication comes from the video channel's encrypted
 * OAuth refresh token via {@link ChannelOAuthService}; no shared or static user token is used.
 * Uploading replacement media is deliberately out of scope.
 */
public class YouTubeVideoPublisher implements VideoPublisher {

    private static final int MAX_DESCRIPTION = 5000;
    private static final String PART = "snippet,status";

    private final AppProperties.Publish.Youtube settings;
    private final Clock clock;
    private final RestClient http;
    private final JsonMapper json = new JsonMapper();
    private final ChannelOAuthService oauth;

    public YouTubeVideoPublisher(AppProperties.Publish.Youtube settings, Clock clock,
                                 ChannelOAuthService oauth) {
        if (settings.getApiBaseUrl() == null || settings.getApiBaseUrl().isBlank()) {
            throw new IllegalStateException("app.publish.youtube.api-base-url must be set");
        }
        this.settings = settings;
        this.clock = clock;
        this.http = RestClient.builder().build();
        this.oauth = oauth;
    }

    @Override
    public PublishReceipt publish(PublishRequest request) {
        if (!isYouTube(request.platform())) {
            throw new PublishingFailedException("YouTube publisher cannot publish platform '"
                    + request.platform() + "' (video " + request.videoId() + ")");
        }
        if (request.accountKey() == null || !request.accountKey().hasChannel()) {
            throw new PublishingFailedException("YouTube publishing requires a platform account key "
                    + "with the video's channelId so the channel owner's OAuth grant can be used "
                    + "(video " + request.videoId() + ")");
        }
        String externalId = request.externalId();
        if (externalId == null || externalId.isBlank()) {
            throw new PublishingFailedException("YouTube publishing requires the video's externalId "
                    + "(the YouTube video id) for video " + request.videoId());
        }

        String token;
        try {
            token = oauth.accessToken(request.accountKey());
        } catch (OAuthException | IllegalStateException e) {
            throw new PublishingFailedException(e.getMessage(), e);
        }
        JsonNode existing = fetchVideo(externalId, token);
        JsonNode snippet = existing.path("snippet");
        JsonNode status = existing.path("status");

        ObjectNode payload = json.createObjectNode();
        payload.put("id", externalId);
        ObjectNode snippetPayload = payload.putObject("snippet");
        requireField(snippet, snippetPayload, "title");
        requireField(snippet, snippetPayload, "categoryId");
        copyIfPresent(snippet, snippetPayload, "tags");
        copyIfPresent(snippet, snippetPayload, "defaultLanguage");
        copyIfPresent(snippet, snippetPayload, "defaultAudioLanguage");
        snippetPayload.put("description", renderDescription(request));

        ObjectNode statusPayload = payload.putObject("status");
        copyIfPresent(status, statusPayload, "privacyStatus");
        copyIfPresent(status, statusPayload, "license");
        copyIfPresent(status, statusPayload, "embeddable");
        copyIfPresent(status, statusPayload, "publicStatsViewable");
        copyIfPresent(status, statusPayload, "selfDeclaredMadeForKids");

        String body = execute(() -> http.put()
                .uri(videosUri(externalId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload.toString())
                .retrieve()
                .body(String.class));

        JsonNode updated = json.readTree(body);
        String updatedId = updated.path("id").asString(externalId);
        return new PublishReceipt("youtube-" + updatedId + "-v" + request.version(), clock.instant());
    }

    private JsonNode fetchVideo(String externalId, String token) {
        String body = execute(() -> http.get()
                .uri(videosUri(externalId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(String.class));
        JsonNode items = json.readTree(body).path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw new PublishingFailedException(
                    "YouTube video '" + externalId + "' was not found or is not accessible");
        }
        return items.get(0);
    }

    private URI videosUri(String externalId) {
        return UriComponentsBuilder.fromUriString(settings.getApiBaseUrl())
                .path("/videos")
                .queryParam("part", PART)
                .queryParam("id", externalId)
                .build()
                .encode()
                .toUri();
    }

    private static String renderDescription(PublishRequest request) {
        StringBuilder description = new StringBuilder();
        description.append("Corrected script · version ").append(request.version()).append("\n\n");
        for (VideoContext.SegmentView segment : request.segments()) {
            if (segment.heading() != null && !segment.heading().isBlank()) {
                description.append("## ").append(segment.heading()).append('\n');
            }
            description.append(segment.narration()).append("\n\n");
        }
        String rendered = description.toString().strip();
        return rendered.length() <= MAX_DESCRIPTION
                ? rendered
                : rendered.substring(0, MAX_DESCRIPTION - 1) + "…";
    }

    private static void requireField(JsonNode source, ObjectNode target, String field) {
        JsonNode value = source.get(field);
        if (value == null || value.isNull()) {
            throw new PublishingFailedException(
                    "YouTube video is missing required snippet field '" + field + "'");
        }
        target.set(field, value);
    }

    private static void copyIfPresent(JsonNode source, ObjectNode target, String field) {
        JsonNode value = source.get(field);
        if (value != null && !value.isNull()) {
            target.set(field, value);
        }
    }

    private static boolean isYouTube(String platform) {
        return platform != null && platform.toLowerCase(Locale.ROOT).contains("youtube");
    }

    private String execute(Supplier<String> call) {
        try {
            return call.get();
        } catch (RestClientResponseException e) {
            throw new PublishingFailedException("YouTube API request failed with status "
                    + e.getStatusCode() + ": " + truncate(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new PublishingFailedException("YouTube API request failed", e);
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 500 ? value : value.substring(0, 500) + "…";
    }
}
