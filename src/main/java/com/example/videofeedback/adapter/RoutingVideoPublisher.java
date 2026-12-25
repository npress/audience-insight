package com.example.videofeedback.adapter;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Routes a video to the adapter registered for its platform, falling back to the local adapter for
 * platforms that do not have an implementation yet. Route order is significant; the first matching
 * platform wins.
 */
public class RoutingVideoPublisher implements VideoPublisher {

    private final List<Route> routes;
    private final VideoPublisher fallback;

    /** Convenience route for the first release: YouTube plus the local fallback. */
    public RoutingVideoPublisher(VideoPublisher youtube, VideoPublisher fallback) {
        this(List.of(new Route("youtube", youtube)), fallback);
    }

    public RoutingVideoPublisher(List<Route> routes, VideoPublisher fallback) {
        if (routes == null || routes.isEmpty()) {
            throw new IllegalArgumentException("At least one platform route is required");
        }
        this.routes = List.copyOf(routes);
        this.fallback = Objects.requireNonNull(fallback, "fallback publisher is required");
    }

    @Override
    public PublishReceipt publish(PublishRequest request) {
        String platform = request.platform() == null
                ? "" : request.platform().toLowerCase(Locale.ROOT);
        for (Route route : routes) {
            if (platform.contains(route.platform())) {
                return route.publisher().publish(request);
            }
        }
        return fallback.publish(request);
    }

    public record Route(String platform, VideoPublisher publisher) {
        public Route {
            if (platform == null || platform.isBlank()) {
                throw new IllegalArgumentException("Route platform is required");
            }
            Objects.requireNonNull(publisher, "route publisher is required");
            platform = platform.toLowerCase(Locale.ROOT);
        }
    }
}
