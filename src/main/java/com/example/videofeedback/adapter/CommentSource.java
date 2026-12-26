package com.example.videofeedback.adapter;

import com.example.videofeedback.domain.Channel;
import com.example.videofeedback.domain.Video;
import java.util.List;

/**
 * Pulls comments for a channel's videos. Add one bean per platform (YouTube, TikTok, ...) and the
 * poller will use it automatically for every active channel with that website.
 */
public interface CommentSource {

    /** Website this source serves, e.g. "YouTube". Matched case-insensitively. */
    String website();

    List<FetchedComment> fetch(Channel channel, List<Video> videos);
}
