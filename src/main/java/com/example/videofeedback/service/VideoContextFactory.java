package com.example.videofeedback.service;

import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.domain.Video;
import com.example.videofeedback.domain.VideoSegment;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Turns a persisted video into the immutable snapshot the reviewer and publisher use. */
@Component
public class VideoContextFactory {

    public VideoContext from(Video video) {
        List<VideoContext.SegmentView> segments = video.getSegments().stream()
                .sorted(Comparator.comparingInt(VideoSegment::getPosition))
                .map(segment -> new VideoContext.SegmentView(
                        segment.getSegmentKey(), segment.getHeading(), segment.getNarration()))
                .toList();
        return new VideoContext(video.getId(), video.getTitle(), video.getCurrentVersion(), segments);
    }
}
