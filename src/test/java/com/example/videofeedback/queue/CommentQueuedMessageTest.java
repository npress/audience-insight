package com.example.videofeedback.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.videofeedback.domain.AccountKey;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.SocialComment;
import com.example.videofeedback.domain.SocialPlatform;
import com.example.videofeedback.domain.Video;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CommentQueuedMessageTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void carriesOnlyTheAccountKeyAndCommentData() throws Exception {
        Channel channel = new Channel("channel-1", "YouTube", "Demo", NOW);
        Video video = new Video("video-1", "Title", "YouTube", "yt-1", NOW);
        video.setChannel(channel);
        SocialComment comment = new SocialComment("comment-1", "YouTube", video, "viewer",
                "Correction: build -> compile", NOW, NOW);
        comment.setChannel(channel);

        CommentQueuedMessage message = CommentQueuedMessage.from(comment, CommentStage.EVALUATION);
        String json = new JsonMapper().writeValueAsString(message);

        assertThat(message.accountKey())
                .isEqualTo(new AccountKey(SocialPlatform.YOUTUBE, "channel-1"));
        assertThat(json).contains("\"accountKey\"", "\"channelId\":\"channel-1\"")
                .doesNotContainIgnoringCase("token")
                .doesNotContainIgnoringCase("secret")
                .doesNotContainIgnoringCase("credential");
        assertThat(message.withStage(CommentStage.ACTION).accountKey()).isEqualTo(message.accountKey());
    }
}
