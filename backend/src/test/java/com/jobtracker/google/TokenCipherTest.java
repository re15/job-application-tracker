package com.jobtracker.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobtracker.config.AppProperties;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class TokenCipherTest {

    private static TokenCipher cipher(String secret) {
        return new TokenCipher(new AppProperties(new AppProperties.Jwt(secret, 60), null, null, null, null, null,
                null, null, null));
    }

    private final TokenCipher cipher = cipher("a-test-secret-that-is-long-enough-123456");

    @Test
    void roundTrips() {
        assertThat(cipher.decrypt(cipher.encrypt("1//refresh-token"))).isEqualTo("1//refresh-token");
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        assertThat(cipher.encrypt("token")).isNotEqualTo(cipher.encrypt("token"));
        assertThat(cipher.encrypt("token")).doesNotContain("token");
    }

    @Test
    void tamperingIsDetected() {
        byte[] bytes = Base64.getDecoder().decode(cipher.encrypt("token"));
        bytes[bytes.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(Base64.getEncoder().encodeToString(bytes)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aDifferentKeyCannotDecrypt() {
        String encrypted = cipher.encrypt("token");
        assertThatThrownBy(() -> cipher("another-secret-that-is-long-enough-987654").decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pkceChallengeIsBase64UrlSha256WithoutPadding() {
        // SHA-256("abc") = ba7816bf...f20015ad (FIPS 180-2 test vector), base64url-encoded without '='.
        assertThat(GoogleCalendarService.challenge("abc")).isEqualTo("ungWv48Bz-pBQUDeXa4iI7ADYaOWF3qctBD_YfIAFa0");
    }
}
