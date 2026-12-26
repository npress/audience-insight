package com.example.videofeedback.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class OAuthTokenCipherTest {

    private static String key(byte fill) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @Test
    void encryptsWithRandomIvAndDecryptsTheSameToken() {
        OAuthTokenCipher cipher = new OAuthTokenCipher(key((byte) 7));

        String first = cipher.encrypt("refresh-token-value");
        String second = cipher.encrypt("refresh-token-value");

        assertThat(first).doesNotContain("refresh-token-value").startsWith("v1:");
        assertThat(second).isNotEqualTo(first);
        assertThat(cipher.decrypt(first)).isEqualTo("refresh-token-value");
        assertThat(cipher.decrypt(second)).isEqualTo("refresh-token-value");
    }

    @Test
    void aDifferentKeyCannotDecryptTheToken() {
        String encrypted = new OAuthTokenCipher(key((byte) 7)).encrypt("refresh-token-value");

        assertThatThrownBy(() -> new OAuthTokenCipher(key((byte) 8)).decrypt(encrypted))
                .isInstanceOf(OAuthException.class);
    }

    @Test
    void refusesToEncryptWhenNoKeyIsConfigured() {
        OAuthTokenCipher cipher = new OAuthTokenCipher("");

        assertThat(cipher.isConfigured()).isFalse();
        assertThatThrownBy(() -> cipher.encrypt("refresh-token-value"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_OAUTH_ENCRYPTION_KEY");
    }
}
