package com.example.videofeedback.web;

import com.example.videofeedback.oauth.ChannelOAuthService;
import com.example.videofeedback.oauth.OAuthAuthorization;
import com.example.videofeedback.oauth.OAuthConnectionStatus;
import com.example.videofeedback.oauth.OAuthException;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Per-channel OAuth connection endpoints. The channel owner opens the authorization URL, grants
 * access on the provider's site, and is redirected back with a one-time state value. Responses
 * never contain access or refresh tokens.
 */
@RestController
@RequestMapping("/api")
public class OAuthController {

    private final ChannelOAuthService oauth;

    public OAuthController(ChannelOAuthService oauth) {
        this.oauth = oauth;
    }

    @GetMapping("/channels/{channelId}/oauth")
    public List<OAuthConnectionStatus> statuses(@PathVariable String channelId) {
        return oauth.statuses(channelId);
    }

    @GetMapping("/channels/{channelId}/oauth/{provider}")
    public OAuthConnectionStatus status(@PathVariable String channelId,
                                        @PathVariable String provider) {
        return oauth.status(channelId, provider);
    }

    @GetMapping("/channels/{channelId}/oauth/{provider}/authorize")
    public OAuthAuthorization authorize(@PathVariable String channelId,
                                        @PathVariable String provider) {
        return oauth.authorize(channelId, provider);
    }

    @DeleteMapping("/channels/{channelId}/oauth/{provider}")
    public ResponseEntity<Void> disconnect(@PathVariable String channelId,
                                           @PathVariable String provider) {
        oauth.disconnect(channelId, provider);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/oauth/{provider}/callback")
    public OAuthConnectionStatus callback(@PathVariable String provider,
                                          @RequestParam(name = "code", required = false) String code,
                                          @RequestParam(name = "state", required = false) String state,
                                          @RequestParam(name = "error", required = false) String error,
                                          @RequestParam(name = "error_description",
                                                  required = false) String errorDescription) {
        if (error != null && !error.isBlank()) {
            throw new OAuthException("Authorization was denied"
                    + (errorDescription == null || errorDescription.isBlank()
                    ? "" : ": " + errorDescription));
        }
        return oauth.callback(provider, code, state);
    }
}
