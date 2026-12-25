package com.example.videofeedback.service;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses interval input as ISO-8601 ("PT4H"), shorthand ("4h", "15m") or whole seconds. */
public final class DurationParser {

    private static final Pattern SHORTHAND =
            Pattern.compile("^\\s*(\\d+)\\s*([smhdw])\\s*$", Pattern.CASE_INSENSITIVE);

    private DurationParser() {
    }

    public static Duration parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("interval is required");
        }
        String value = raw.strip();
        try {
            return Duration.parse(value.toUpperCase(Locale.ROOT));
        } catch (DateTimeParseException ignored) {
            // fall through to the friendlier formats
        }
        Matcher matcher = SHORTHAND.matcher(value);
        if (matcher.matches()) {
            long amount = Long.parseLong(matcher.group(1));
            return switch (matcher.group(2).toLowerCase(Locale.ROOT)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                case "d" -> Duration.ofDays(amount);
                case "w" -> Duration.ofDays(Math.multiplyExact(amount, 7));
                default -> throw new IllegalArgumentException("Unsupported interval unit in '" + raw + "'");
            };
        }
        if (value.matches("\\d+")) {
            return Duration.ofSeconds(Long.parseLong(value));
        }
        throw new IllegalArgumentException(
                "Unsupported interval '" + raw + "'. Use ISO-8601 (PT4H), shorthand (4h) or whole seconds.");
    }

    /** Returns {@code null} when the value is absent, so callers can express "inherit the default". */
    public static Duration parseOptional(String raw) {
        return raw == null || raw.isBlank() ? null : parse(raw);
    }

    /** Human-readable form used in API notices, e.g. {@code 4 hours} or {@code 90 minutes}. */
    public static String humanize(Duration duration) {
        long seconds = duration.getSeconds();
        if (seconds % 86_400 == 0) {
            return count(seconds / 86_400, "day");
        }
        if (seconds % 3_600 == 0) {
            return count(seconds / 3_600, "hour");
        }
        if (seconds % 60 == 0) {
            return count(seconds / 60, "minute");
        }
        return count(seconds, "second");
    }

    private static String count(long amount, String unit) {
        return amount + " " + unit + (amount == 1 ? "" : "s");
    }
}
