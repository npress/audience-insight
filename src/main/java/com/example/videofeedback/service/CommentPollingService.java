package com.example.videofeedback.service;

import com.example.videofeedback.adapter.CommentSource;
import com.example.videofeedback.adapter.CommentSourceRegistry;
import com.example.videofeedback.adapter.FetchedComment;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.repository.ChannelRepository;
import com.example.videofeedback.repository.VideoRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Pulls comments from every active channel using the adapter registered for its website. */
@Service
public class CommentPollingService {

    private static final Logger log = LoggerFactory.getLogger(CommentPollingService.class);

    private final ChannelRepository channels;
    private final VideoRepository videos;
    private final CommentSourceRegistry sources;
    private final CommentIngestionService ingestion;

    public CommentPollingService(ChannelRepository channels, VideoRepository videos,
                                 CommentSourceRegistry sources, CommentIngestionService ingestion) {
        this.channels = channels;
        this.videos = videos;
        this.sources = sources;
        this.ingestion = ingestion;
    }

    public PollReport pollActiveChannels() {
        int activeChannels = 0;
        int sourcesUsed = 0;
        int fetched = 0;
        int ingested = 0;
        int duplicates = 0;
        int unmatched = 0;

        for (Channel channel : channels.findByActiveTrueOrderByWebsiteAscNameAsc()) {
            activeChannels++;
            List<CommentSource> channelSources = sources.forWebsite(channel.getWebsite());
            if (channelSources.isEmpty()) {
                continue;
            }
            List<Video> channelVideos = videos.findByChannelId(channel.getId());
            for (CommentSource source : channelSources) {
                sourcesUsed++;
                List<FetchedComment> comments = source.fetch(channel, channelVideos);
                fetched += comments.size();
                for (FetchedComment comment : comments) {
                    Video video = match(channelVideos, comment.videoExternalId());
                    if (video == null) {
                        unmatched++;
                        continue;
                    }
                    IngestResult result = ingestion.ingest(video.getId(),
                            new IngestComment(comment.commentId(), channel.getId(), comment.author(),
                                    comment.text(), comment.postedAt()));
                    if (result == IngestResult.INGESTED) {
                        ingested++;
                    } else {
                        duplicates++;
                    }
                }
            }
        }
        log.debug("Poll finished: channels={}, sources={}, fetched={}, new={}, duplicates={}, unmatched={}",
                activeChannels, sourcesUsed, fetched, ingested, duplicates, unmatched);
        return new PollReport(activeChannels, sourcesUsed, fetched, ingested, duplicates, unmatched);
    }

    private static Video match(List<Video> videos, String externalId) {
        if (externalId == null) {
            return null;
        }
        return videos.stream()
                .filter(video -> externalId.equals(video.getExternalId()))
                .findFirst()
                .orElse(null);
    }
}
