package com.example.videofeedback.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Content fingerprint of a proposed change. Two comments that ask for the same edit produce the same
 * hash, which lets the change log de-duplicate them even when their wording differs.
 */
@Component
public class ChangeFingerprint {

    private static final Pattern NOISE = Pattern.compile("[^\\p{L}\\p{N}\\s._\\-/:+%]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    public String of(String videoId, String segmentKey, String proposedNarration) {
        String normalized = normalize(segmentKey) + "|" + normalize(proposedNarration);
        return sha256(videoId + "|" + normalized);
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        normalized = NOISE.matcher(normalized).replaceAll(" ");
        normalized = WHITESPACE.matcher(normalized).replaceAll(" ").strip();
        normalized = normalized.replaceAll("[.,;:!?]+$", "").strip();
        return normalized;
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
