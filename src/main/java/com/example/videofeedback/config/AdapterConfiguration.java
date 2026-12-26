package com.example.videofeedback.config;

import com.example.videofeedback.adapter.LocalVideoPublisher;
import com.example.videofeedback.adapter.RoutingVideoPublisher;
import com.example.videofeedback.adapter.VideoPublisher;
import com.example.videofeedback.adapter.youtube.YouTubeVideoPublisher;
import com.example.videofeedback.oauth.ChannelOAuthService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AdapterConfiguration {

    /**
     * Chooses the platform adapter. With {@code app.publish.youtube.enabled=true} YouTube videos are
     * pushed to the YouTube Data API while other platforms keep using the local logging publisher.
     */
    @Bean
    @ConditionalOnMissingBean(VideoPublisher.class)
    public VideoPublisher videoPublisher(AppProperties properties, Clock clock,
                                         ChannelOAuthService oauth) {
        VideoPublisher local = new LocalVideoPublisher(clock);
        if (properties.getPublish().getYoutube().isEnabled()) {
            return new RoutingVideoPublisher(
                    new YouTubeVideoPublisher(properties.getPublish().getYoutube(), clock, oauth),
                    local);
        }
        return local;
    }
}
