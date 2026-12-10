package com.zette.backend.domain.integration.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class GoogleCalendarTokenCipherTest {

    private final GoogleCalendarTokenCipher cipher = new GoogleCalendarTokenCipher(
            Base64.getEncoder().encodeToString("01234567890123456789012345678901".getBytes()));

    @Test
    void encryptsAndDecryptsToken() {
        String encrypted = cipher.encrypt("refresh-token-value");

        assertThat(encrypted).isNotEqualTo("refresh-token-value");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("refresh-token-value");
    }

    @Test
    void encryptsSameTokenToDifferentCiphertext() {
        assertThat(cipher.encrypt("access-token"))
                .isNotEqualTo(cipher.encrypt("access-token"));
    }

    @Test
    void rejectsTooShortEncryptedPayload() {
        assertThatThrownBy(() -> cipher.decrypt("c2hvcnQ="))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("복호화하지 못했습니다");
    }
}
