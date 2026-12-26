package com.example.videofeedback.filter;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Cheap, deterministic gate in front of the AI filter. It rejects empty comments and the most common
 * spam patterns without spending a model call. It deliberately errs on the side of letting unusual
 * technical wording through; the semantic filter is the next stage.
 */
@Component
public class SpamFilter {

    private static final Pattern URL = Pattern.compile("https?://", Pattern.CASE_INSENSITIVE);
    private static final Pattern REPEATED = Pattern.compile("(.)\\1{14,}");
    private static final List<String> SPAM_PHRASES = List.of(
            "free crypto", "click here", "dm me", "whatsapp", "telegram", "giveaway",
            "buy followers", "casino", "viagra", "check my profile", "promo code",
            "subscribe to my", "make money fast");

    public SpamCheck check(String text) {
        if (text == null || text.isBlank()) {
            return SpamCheck.spam("blank comment");
        }
        String trimmed = text.strip();
        if (trimmed.length() < 3) {
            return SpamCheck.spam("comment is too short");
        }
        if (URL.matcher(trimmed).results().count() > 3) {
            return SpamCheck.spam("too many links");
        }
        if (REPEATED.matcher(trimmed).find()) {
            return SpamCheck.spam("repeated-character spam");
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (String phrase : SPAM_PHRASES) {
            if (lower.contains(phrase)) {
                return SpamCheck.spam("spam phrase: " + phrase);
            }
        }
        return SpamCheck.allowed();
    }
}
