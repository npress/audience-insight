package com.example.videofeedback.filter;

/** Result of the cheap abuse gate that runs before any AI call. */
public record SpamCheck(boolean spam, String reason) {

    public static SpamCheck allowed() {
        return new SpamCheck(false, null);
    }

    public static SpamCheck spam(String reason) {
        return new SpamCheck(true, reason);
    }
}
