package com.example.videofeedback.demo;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.repository.VideoRepository;
import com.example.videofeedback.service.ChannelService;
import com.example.videofeedback.service.VideoService;
import com.example.videofeedback.web.dto.CreateVideoRequest;
import com.example.videofeedback.web.dto.SegmentRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Seeds one channel and one video so the demo endpoints have something to work with. */
@Component
@ConditionalOnProperty(prefix = "app.demo", name = "seed", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String DEMO_EXTERNAL_ID = "demo-video-1";

    private final ChannelService channels;
    private final VideoService videos;
    private final VideoRepository videoRepository;

    public DemoDataSeeder(ChannelService channels, VideoService videos, VideoRepository videoRepository) {
        this.channels = channels;
        this.videos = videos;
        this.videoRepository = videoRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean exists = videoRepository.findAllDetailed().stream()
                .map(Video::getExternalId)
                .anyMatch(DEMO_EXTERNAL_ID::equals);
        if (exists) {
            return;
        }
        Channel channel = channels.add("YouTube", "Demo Tech Channel");
        videos.create(new CreateVideoRequest(
                "Benchmarking Postgres 15 on a Raspberry Pi",
                "YouTube",
                DEMO_EXTERNAL_ID,
                channel.getId(),
                List.of(
                        new SegmentRequest("intro", "Introduction",
                                "In this video we benchmark Postgres 15 on a Raspberry Pi 4 and compare it with SQLite."),
                        new SegmentRequest("code-sample", "Build steps",
                                "Run the command npm run build to compile the project before starting the server."),
                        new SegmentRequest("results", "Results",
                                "The benchmark processed 1200 requests per second at version 2.3."))));
        log.info("Seeded demo channel '{}' and video '{}'", channel.getName(), DEMO_EXTERNAL_ID);
    }
}
