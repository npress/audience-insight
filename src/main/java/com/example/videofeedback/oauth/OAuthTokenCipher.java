package com.example.videofeedback.oauth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM envelope for refresh tokens. The key is supplied by the deployment through
 * {@code APP_OAUTH_ENCRYPTION_KEY}; plaintext tokens are never written to the database or logs.
 */
@Component
public class OAuthTokenCipher {

    private static final String PREFIX = "v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public OAuthTokenCipher(@Value("${app.oauth.encryption-key:}") String encodedKey) {
        if (encodedKey == null || encodedKey.isBlank()) {
            this.key = null;
            return;
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encodedKey.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("app.oauth.encryption-key must be base64-encoded", e);
        }
        if (bytes.length != 32) {
            throw new IllegalStateException(
                    "app.oauth.encryption-key must decode to exactly 32 bytes (AES-256)");
        }
        this.key = new SecretKeySpec(bytes, "AES");
    }

    public boolean isConfigured() {
        return key != null;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            throw new OAuthException("Cannot encrypt an empty OAuth token");
        }
        requireKey();
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            return PREFIX + ":" + encoder.encodeToString(iv) + ":"
                    + encoder.encodeToString(encrypted);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to encrypt OAuth token", e);
        }
    }

    public String decrypt(String encrypted) {
        requireKey();
        if (encrypted == null || encrypted.isBlank()) {
            throw new OAuthException("OAuth token is missing");
        }
        String[] parts = encrypted.split(":", 3);
        if (parts.length != 3 || !PREFIX.equals(parts[0])) {
            throw new OAuthException("OAuth token has an unsupported encryption envelope");
        }
        try {
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] iv = decoder.decode(parts[1]);
            byte[] ciphertext = decoder.decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new OAuthException("OAuth token could not be decrypted", e);
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("OAuth token encryption is not configured. Set "
                    + "APP_OAUTH_ENCRYPTION_KEY to a base64-encoded 32-byte key.");
        }
    }
}
