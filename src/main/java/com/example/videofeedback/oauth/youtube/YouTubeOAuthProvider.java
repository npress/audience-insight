package com.example.videofeedback.oauth.youtube;

import com.example.videofeedback.config.AppProperties;
import com.example.videofeedback.domain.SocialPlatform;
import com.example.videofeedback.oauth.OAuthAccessToken;
import com.example.videofeedback.oauth.OAuthException;
import com.example.videofeedback.oauth.OAuthProvider;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google OAuth 2.0 adapter for the YouTube Data API. The authorization request asks for offline
 * access and explicit consent so Google returns a refresh token for the channel owner.
 */
@Component
public class YouTubeOAuthProvider implements OAuthProvider {

    public static final String ID = "youtube";
    private static final String AUTHORIZATION_CODE = "authorization_code";
    private static final String REFRESH_TOKEN = "refresh_token";

    private final AppProperties.OAuth.Youtube settings;
    private final Clock clock;
    private final RestClient http = RestClient.builder().build();
    private final JsonMapper json = new JsonMapper();

    public YouTubeOAuthProvider(AppProperties properties, Clock clock) {
        this.settings = properties.getOauth().getYoutube();
        this.clock = clock;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean supports(String website) {
        return SocialPlatform.YOUTUBE.matches(website);
    }

    @Override
    public String authorizationUrl(String state) {
        requireConfiguration();
        return UriComponentsBuilder.fromUriString(settings.getAuthorizationUri())
                .queryParam("client_id", settings.getClientId())
                .queryParam("redirect_uri", settings.getRedirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", String.join(" ", settings.getScopes()))
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
    }

    @Override
    public String exchangeCode(String code) {
        requireConfiguration();
        String form = "grant_type=" + AUTHORIZATION_CODE
                + "&client_id=" + encode(settings.getClientId())
                + "&client_secret=" + encode(settings.getClientSecret())
                + "&code=" + encode(code)
                + "&redirect_uri=" + encode(settings.getRedirectUri());
        JsonNode response = postToken(form);
        String refreshToken = response.path(REFRESH_TOKEN).asString("");
        if (refreshToken.isBlank()) {
            String error = response.path("error").asString("");
            String description = response.path("error_description").asString("");
            throw new OAuthException("Google did not return a refresh token"
                    + (error.isBlank() ? "" : " (" + error + ")")
                    + (description.isBlank() ? "" : ": " + description)
                    + ". Re-authorize the channel and grant offline access.");
        }
        return refreshToken;
    }

    @Override
    public OAuthAccessToken refreshAccessToken(String refreshToken) {
        requireConfiguration();
        String form = "grant_type=" + REFRESH_TOKEN
                + "&client_id=" + encode(settings.getClientId())
                + "&client_secret=" + encode(settings.getClientSecret())
                + "&refresh_token=" + encode(refreshToken);
        JsonNode response = postToken(form);
        String accessToken = response.path("access_token").asString("");
        if (accessToken.isBlank()) {
            throw new OAuthException("Google token endpoint returned no access token");
        }
        long expiresIn = response.path("expires_in").asLong(3600);
        return new OAuthAccessToken(accessToken,
                clock.instant().plusSeconds(Math.max(60, expiresIn - 60)));
    }

    private JsonNode postToken(String form) {
        try {
            String body = http.post()
                    .uri(settings.getTokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            return json.readTree(body == null ? "{}" : body);
        } catch (RestClientResponseException e) {
            throw new OAuthException("Google token request failed with status "
                    + e.getStatusCode() + ": " + truncate(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new OAuthException("Google token request failed", e);
        }
    }

    private void requireConfiguration() {
        if (!hasText(settings.getClientId()) || !hasText(settings.getClientSecret())
                || !hasText(settings.getRedirectUri())
                || !hasText(settings.getAuthorizationUri())
                || !hasText(settings.getTokenUri())
                || settings.getScopes() == null || settings.getScopes().isEmpty()) {
            throw new IllegalStateException("YouTube OAuth is not configured. Set "
                    + "YOUTUBE_CLIENT_ID, YOUTUBE_CLIENT_SECRET, and YOUTUBE_REDIRECT_URI.");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 500 ? value : value.substring(0, 500) + "…";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
