package com.example.videofeedback.ai;

import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Loads the reviewer prompts and renders them. A file holds the system message, then a line with
 * {@code ===USER===}, then the user message. Values are substituted in a single pass so comment text
 * can never be re-interpreted as a template.
 */
@Component
public class PromptLibrary {

    private static final Pattern TOKEN = Pattern.compile("\\{\\{(\\w+)}}");
    private static final String USER_MARKER = "===USER===";

    private final PromptPair triage;
    private final PromptPair extract;
    private final PromptPair accuracy;

    public PromptLibrary(@Value("classpath:prompts/triage.st") Resource triage,
                         @Value("classpath:prompts/extract.st") Resource extract,
                         @Value("classpath:prompts/accuracy.st") Resource accuracy) {
        this.triage = load(triage);
        this.extract = load(extract);
        this.accuracy = load(accuracy);
    }

    public PromptPair triage(VideoContext video, SocialCommentView comment) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("title", video.title());
        values.put("comment", comment.text());
        return triage.render(values);
    }

    public PromptPair extract(VideoContext video, SocialCommentView comment) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("title", video.title());
        values.put("version", Integer.toString(video.version()));
        values.put("script", video.renderedScript());
        values.put("comment", comment.text());
        values.put("segmentKeys", video.segmentKeysCsv());
        return extract.render(values);
    }

    public PromptPair accuracy(VideoContext video, CorrectionProposal proposal) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("title", video.title());
        values.put("version", Integer.toString(video.version()));
        values.put("script", video.renderedScript());
        values.put("segmentKey", proposal.segmentKey());
        values.put("issue", nullToEmpty(proposal.issueSummary()));
        values.put("before", nullToEmpty(proposal.previousNarration()));
        values.put("after", nullToEmpty(proposal.proposedNarration()));
        return accuracy.render(values);
    }

    private static PromptPair load(Resource resource) {
        String raw;
        try {
            raw = resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read prompt " + resource, e);
        }
        int marker = raw.indexOf(USER_MARKER);
        if (marker < 0) {
            throw new IllegalStateException("Prompt " + resource + " is missing the " + USER_MARKER + " marker");
        }
        String system = raw.substring(0, marker).strip();
        String user = raw.substring(marker + USER_MARKER.length()).strip();
        return new PromptPair(system, user);
    }

    private static String render(String template, Map<String, String> values) {
        Matcher matcher = TOKEN.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String replacement = values.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement == null ? "" : replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    public record PromptPair(String system, String user) {
        PromptPair render(Map<String, String> values) {
            return new PromptPair(PromptLibrary.render(system, values), PromptLibrary.render(user, values));
        }
    }
}
