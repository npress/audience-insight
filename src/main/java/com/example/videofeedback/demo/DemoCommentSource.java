package com.example.videofeedback.demo;

import com.example.videofeedback.adapter.CommentSource;
import com.example.videofeedback.adapter.FetchedComment;
import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.Video;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in comment source for the demo. It returns a fixed set of comments per demo video; the
 * ingestion de-duplication makes the repeated fetches harmless.
 */
@Component
@ConditionalOnProperty(prefix = "app.demo", name = "seed", havingValue = "true")
public class DemoCommentSource implements CommentSource {

    private static final String DEMO_EXTERNAL_ID = "demo-video-1";

    @Override
    public String website() {
        return "YouTube";
    }

    @Override
    public List<FetchedComment> fetch(Channel channel, List<Video> videos) {
        List<FetchedComment> comments = new ArrayList<>();
        for (Video video : videos) {
            if (!DEMO_EXTERNAL_ID.equals(video.getExternalId())) {
                continue;
            }
            comments.add(new FetchedComment(video.getExternalId(), "demo-subjective-1", "ada_fan",
                    "Absolutely love this video, best channel ever! 🔥", Instant.parse("2026-01-01T10:00:00Z")));
            comments.add(new FetchedComment(video.getExternalId(), "demo-technical-1", "grace_h",
                    "Correction: npm run build -> npm run compile. Everything else is great.",
                    Instant.parse("2026-01-01T10:05:00Z")));
            comments.add(new FetchedComment(video.getExternalId(), "demo-technical-2", "linus_t",
                    "The build step is wrong: npm run build -> npm run compile",
                    Instant.parse("2026-01-01T10:07:00Z")));
            comments.add(new FetchedComment(video.getExternalId(), "demo-question-1", "barbara_l",
                    "Is the version 2.3 or 2.4? Not sure.", Instant.parse("2026-01-01T10:09:00Z")));
        }
        return comments;
    }
}
