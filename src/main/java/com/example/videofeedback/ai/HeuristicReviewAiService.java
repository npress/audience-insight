package com.example.videofeedback.ai;

import com.example.videofeedback.ai.model.AccuracyAssessment;
import com.example.videofeedback.ai.model.CommentClassification;
import com.example.videofeedback.ai.model.CorrectionExtraction;
import com.example.videofeedback.ai.model.CorrectionProposal;
import com.example.videofeedback.ai.model.SocialCommentView;
import com.example.videofeedback.ai.model.VideoContext;
import com.example.videofeedback.domain.AccuracyVerdict;
import com.example.videofeedback.domain.TriageType;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, offline reviewer. It exists so the application boots and can be demonstrated
 * without an LLM key, and so the orchestration has a dependency-free implementation to test against.
 * The LLM reviewer makes the real accuracy judgements; this one only accepts explicit
 * "old -&gt; new" style corrections.
 */
public class HeuristicReviewAiService implements ReviewAiService {

    private static final List<String> SUBJECTIVE_MARKERS = List.of(
            "love", "loved", "hate", "awesome", "amazing", "great", "best", "worst", "boring",
            "thanks", "thank you", "clickbait", "funny", "cool", "nice", "subscribed", "keep it up",
            "underrated", "overrated", "fantastic", "terrible", "meh", "waste of time", "please make",
            "do more", "🔥", "😂", "😍", "❤", "👍");

    private static final List<String> TECHNICAL_MARKERS = List.of(
            "wrong", "incorrect", "actually", "should be", "correction", "typo", "error", "mistake",
            "formula", "equation", "compile", "compiler", "syntax", "api", "version", "command",
            "flag", "variable", "function", "unit", "meters", "kilograms", "percent", "timestamp",
            "link", "source", "citation", "does not work", "doesn't work", "instead of", "missing",
            "outdated", "deprecated", "build", "code", "database", "query", "http", "json", "url",
            "port", "runtime");

    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "the", "and", "for", "with", "this", "that", "you", "are", "was", "were", "have", "has",
            "will", "from", "they", "them", "then", "than", "but", "not", "all", "can", "its", "your",
            "our", "out", "use", "using", "into", "about", "just", "very", "really", "should", "would",
            "could", "does", "did", "video", "comment", "please", "thanks", "there", "here", "what"));

    private static final Pattern ARROW = Pattern.compile("->|=>|→");
    private static final Pattern REPLACE_WITH = Pattern.compile(
            "(?i)\\breplace\\s+(.+?)\\s+with\\s+(.+?)\\s*[.!]?\\s*$");
    private static final Pattern SHOULD_BE_QUOTED = Pattern.compile(
            "(?i)[\"'“”`]([^\"'“”`]{2,80})[\"'“”`]\\s+should be\\s+[\"'“”`]([^\"'“”`]{1,80})[\"'“”`]");
    private static final Pattern CLAUSE_SPLIT = Pattern.compile("[.!?;:\\n]");
    private static final Pattern FILLER_PREFIX = Pattern.compile(
            "(?i)^(correction|fix|change it to|change to|change|actually it is|actually it's|actually|"
                    + "it should be|it is|it's|should be|use|no|wrong)\\b[:\\s-]*");

    @Override
    public String providerName() {
        return "heuristic-offline";
    }

    @Override
    public CommentClassification classify(VideoContext video, SocialCommentView comment) {
        String text = lower(comment.text());
        int subjective = countMarkers(text, SUBJECTIVE_MARKERS);
        int technical = countMarkers(text, TECHNICAL_MARKERS) + (text.matches(".*\\d.*") ? 1 : 0);

        if (technical == 0) {
            return new CommentClassification(TriageType.SUBJECTIVE, 0.9,
                    "No checkable technical claim detected.");
        }
        if (subjective == 0) {
            return new CommentClassification(TriageType.TECHNICAL, clamp(0.6 + 0.1 * technical),
                    "Contains technical markers and a checkable claim.");
        }
        if (technical > subjective) {
            return new CommentClassification(TriageType.TECHNICAL,
                    clamp(0.55 + 0.05 * (technical - subjective)),
                    "Technical claim dominates the subjective language.");
        }
        return new CommentClassification(TriageType.SUBJECTIVE,
                clamp(0.55 + 0.05 * (subjective - technical)),
                "Subjective language dominates any technical wording.");
    }

    @Override
    public CorrectionExtraction extractCorrection(VideoContext video, SocialCommentView comment) {
        String text = comment.text() == null ? "" : comment.text().trim();
        Optional<VideoContext.SegmentView> target = bestSegment(video, text);
        if (target.isEmpty()) {
            return CorrectionExtraction.notActionable("No segment matched the comment.");
        }
        VideoContext.SegmentView segment = target.get();
        Optional<Replacement> replacement = findReplacement(text, segment.narration());
        if (replacement.isEmpty()) {
            return CorrectionExtraction.notActionable("No explicit old -> new correction found.");
        }
        Replacement change = replacement.get();
        String proposed = replaceIgnoreCase(segment.narration(), change.oldValue(), change.newValue());
        if (proposed.equals(segment.narration())) {
            return CorrectionExtraction.notActionable("The correction would not change the segment.");
        }
        String issue = "In segment '%s', '%s' should be '%s'."
                .formatted(segment.segmentKey(), change.oldValue(), change.newValue());
        return new CorrectionExtraction(true, segment.segmentKey(), proposed, issue,
                "Rule-based extraction (offline mode).", 0.7);
    }

    @Override
    public AccuracyAssessment assessAccuracy(VideoContext video, CorrectionProposal proposal) {
        if (proposal == null || !proposal.changesSomething()) {
            return AccuracyAssessment.uncertain("Nothing to verify.");
        }
        return new AccuracyAssessment(AccuracyVerdict.ACCURATE, 0.8,
                "Offline heuristic: an explicit, applicable correction was found in the last published version.");
    }

    private Optional<VideoContext.SegmentView> bestSegment(VideoContext video, String comment) {
        Set<String> commentTokens = tokens(comment);
        VideoContext.SegmentView best = null;
        int bestScore = 0;
        for (VideoContext.SegmentView segment : video.segments()) {
            Set<String> segmentTokens = tokens(segment.narration() + " " + nullToEmpty(segment.heading()));
            int score = 0;
            for (String token : commentTokens) {
                if (segmentTokens.contains(token)) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = segment;
            }
        }
        return Optional.ofNullable(best);
    }

    private Optional<Replacement> findReplacement(String comment, String narration) {
        Matcher arrow = ARROW.matcher(comment);
        if (arrow.find()) {
            String left = comment.substring(0, arrow.start());
            String right = comment.substring(arrow.end());
            Optional<Replacement> arrowPair = pair(lastClause(left), firstClause(right), narration);
            if (arrowPair.isPresent()) {
                return arrowPair;
            }
        }

        Matcher replace = REPLACE_WITH.matcher(comment);
        if (replace.find()) {
            Optional<Replacement> replacePair = pair(clean(replace.group(1)), clean(replace.group(2)), narration);
            if (replacePair.isPresent()) {
                return replacePair;
            }
        }

        Matcher quoted = SHOULD_BE_QUOTED.matcher(comment);
        if (quoted.find()) {
            Optional<Replacement> quotedPair = pair(clean(quoted.group(1)), clean(quoted.group(2)), narration);
            if (quotedPair.isPresent()) {
                return quotedPair;
            }
        }

        int shouldBe = indexOfIgnoreCase(comment, " should be ");
        if (shouldBe > 0) {
            String oldValue = lastClause(comment.substring(0, shouldBe));
            String newValue = firstClause(comment.substring(shouldBe + " should be ".length()));
            if (isValueLike(oldValue)) {
                return pair(oldValue, newValue, narration);
            }
        }
        return Optional.empty();
    }

    private Optional<Replacement> pair(String oldValue, String newValue, String narration) {
        if (oldValue == null || newValue == null) {
            return Optional.empty();
        }
        String left = clean(oldValue);
        String right = clean(newValue);
        if (left.length() < 2 || right.isEmpty() || left.equalsIgnoreCase(right)) {
            return Optional.empty();
        }
        if (!containsIgnoreCase(narration, left)) {
            return Optional.empty();
        }
        return Optional.of(new Replacement(left, right));
    }

    private static int countMarkers(String text, List<String> markers) {
        int count = 0;
        for (String marker : markers) {
            if (text.contains(marker)) {
                count++;
            }
        }
        return count;
    }

    private static Set<String> tokens(String text) {
        Set<String> tokens = new HashSet<>();
        for (String token : lower(text).split("[^a-z0-9]+")) {
            if (token.length() >= 3 && !STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static String lastClause(String value) {
        String[] parts = CLAUSE_SPLIT.split(value);
        for (int i = parts.length - 1; i >= 0; i--) {
            String candidate = clean(parts[i]);
            if (!candidate.isBlank()) {
                return candidate;
            }
        }
        return "";
    }

    private static String firstClause(String value) {
        for (String part : CLAUSE_SPLIT.split(value)) {
            String candidate = clean(part);
            if (!candidate.isBlank()) {
                return candidate;
            }
        }
        return "";
    }

    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.strip();
        value = value.replaceAll("^[\"'“”`]+", "").replaceAll("[\"'“”`]+$", "");
        String previous;
        do {
            previous = value;
            value = FILLER_PREFIX.matcher(value).replaceFirst("");
        } while (!value.equals(previous));
        value = value.replaceAll("[.,;:!?]+$", "");
        return value.strip();
    }

    private static boolean isValueLike(String value) {
        return value != null && value.matches(".*[0-9._/:\\-].*");
    }

    private static String replaceIgnoreCase(String text, String target, String replacement) {
        Pattern pattern = Pattern.compile(Pattern.quote(target), Pattern.CASE_INSENSITIVE);
        return pattern.matcher(text).replaceAll(Matcher.quoteReplacement(replacement));
    }

    private static boolean containsIgnoreCase(String text, String needle) {
        return indexOfIgnoreCase(text, needle) >= 0;
    }

    private static int indexOfIgnoreCase(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private record Replacement(String oldValue, String newValue) {
    }
}
