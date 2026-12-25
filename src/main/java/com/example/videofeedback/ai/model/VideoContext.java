package com.example.videofeedback.ai.model;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Snapshot of the last published version of a video, handed to the reviewer. The AI always judges a
 * comment against this snapshot, never against staged-but-unpublished edits.
 */
public record VideoContext(String videoId, String title, int version, List<SegmentView> segments) {

    public record SegmentView(String segmentKey, String heading, String narration) {
    }

    public Optional<SegmentView> findSegment(String segmentKey) {
        if (segmentKey == null || segmentKey.isBlank()) {
            return Optional.empty();
        }
        String key = segmentKey.trim();
        return segments.stream()
                .filter(segment -> segment.segmentKey().equalsIgnoreCase(key))
                .findFirst();
    }

    public String segmentKeysCsv() {
        return segments.stream().map(SegmentView::segmentKey).collect(Collectors.joining(", "));
    }

    public String renderedScript() {
        StringBuilder script = new StringBuilder();
        script.append("Video: ").append(title)
                .append(" (last published version ").append(version).append(")\n");
        for (SegmentView segment : segments) {
            script.append("\n[segmentKey: ").append(segment.segmentKey()).append(']');
            if (segment.heading() != null && !segment.heading().isBlank()) {
                script.append(' ').append(segment.heading());
            }
            script.append('\n').append(segment.narration()).append('\n');
        }
        return script.toString();
    }
}
