package com.example.videofeedback.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.videofeedback.ai.model.VideoContext;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RoutingVideoPublisherTest {

    private final AtomicReference<String> chosen = new AtomicReference<>();

    @Test
    void sendsYouTubeVideosToTheYouTubeAdapter() {
        VideoPublisher routing = new RoutingVideoPublisher(
                request -> {
                    chosen.set("youtube");
                    return new PublishReceipt("youtube", Instant.EPOCH);
                },
                request -> {
                    chosen.set("fallback");
                    return new PublishReceipt("fallback", Instant.EPOCH);
                });

        routing.publish(request("YouTube"));
        assertThat(chosen).hasValue("youtube");

        routing.publish(request("youtube.com"));
        assertThat(chosen).hasValue("youtube");
    }

    @Test
    void leavesOtherPlatformsOnTheFallbackAdapter() {
        VideoPublisher routing = new RoutingVideoPublisher(
                request -> {
                    chosen.set("youtube");
                    return new PublishReceipt("youtube", Instant.EPOCH);
                },
                request -> {
                    chosen.set("fallback");
                    return new PublishReceipt("fallback", Instant.EPOCH);
                });

        routing.publish(request("TikTok"));

        assertThat(chosen).hasValue("fallback");
    }

    @Test
    void routesMultiplePlatformsByTheirRegisteredAdapter() {
        VideoPublisher routing = new RoutingVideoPublisher(List.of(
                new RoutingVideoPublisher.Route("youtube", request -> {
                    chosen.set("youtube");
                    return new PublishReceipt("youtube", Instant.EPOCH);
                }),
                new RoutingVideoPublisher.Route("tiktok", request -> {
                    chosen.set("tiktok");
                    return new PublishReceipt("tiktok", Instant.EPOCH);
                })),
                request -> {
                    chosen.set("fallback");
                    return new PublishReceipt("fallback", Instant.EPOCH);
                });

        routing.publish(request("TikTok"));
        assertThat(chosen).hasValue("tiktok");

        routing.publish(request("Instagram"));
        assertThat(chosen).hasValue("fallback");
    }

    private static PublishRequest request(String platform) {
        return new PublishRequest("video-1", 1, "Title", platform, "channel-1", "ext-1",
                List.of(new VideoContext.SegmentView("intro", "Intro", "Text.")));
    }
}
