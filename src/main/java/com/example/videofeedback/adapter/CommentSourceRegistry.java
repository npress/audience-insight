package com.example.videofeedback.adapter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Indexes the available {@link CommentSource} beans by website. */
@Component
public class CommentSourceRegistry {

    private final Map<String, List<CommentSource>> byWebsite = new HashMap<>();

    public CommentSourceRegistry(List<CommentSource> sources) {
        for (CommentSource source : sources) {
            byWebsite.computeIfAbsent(source.website().toLowerCase(Locale.ROOT), key -> new ArrayList<>())
                    .add(source);
        }
    }

    public List<CommentSource> forWebsite(String website) {
        if (website == null) {
            return List.of();
        }
        return byWebsite.getOrDefault(website.toLowerCase(Locale.ROOT), List.of());
    }
}
