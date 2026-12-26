package com.example.videofeedback.adapter;

import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.domain.AccountKey;
import java.util.List;

/**
 * A republish request handed to a platform adapter. Idempotency key is (videoId, version). The
 * request carries an {@link AccountKey}, never a token; the adapter resolves the token through the
 * Spring-managed OAuth service at execution time.
 */
public record PublishRequest(String videoId, int version, String title, String platform,
                             AccountKey accountKey, String externalId,
                             List<VideoContext.SegmentView> segments) {

    public PublishRequest(String videoId, int version, String title, String platform,
                          String channelId, String externalId,
                          List<VideoContext.SegmentView> segments) {
        this(videoId, version, title, platform, AccountKey.from(channelId, platform), externalId,
                segments);
    }

    /** Compatibility for callers that do not publish through a channel-specific adapter. */
    public PublishRequest(String videoId, int version, String title, String platform,
                          String externalId, List<VideoContext.SegmentView> segments) {
        this(videoId, version, title, platform, (AccountKey) null, externalId, segments);
    }

    public String channelId() {
        return accountKey == null ? null : accountKey.channelId();
    }
}
