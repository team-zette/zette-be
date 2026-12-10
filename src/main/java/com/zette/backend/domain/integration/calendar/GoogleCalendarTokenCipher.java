package com.zette.backend.domain.integration.calendar;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GoogleCalendarTokenCipher {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH = 128;

    private final byte[] key;
    private final SecureRandom secureRandom = new SecureRandom();

    public GoogleCalendarTokenCipher(
            @Value("${zette.google-calendar.token-encryption-key:}") String encodedKey) {
        if (encodedKey == null || encodedKey.isBlank()) {
            this.key = null;
            return;
        }
        try {
            this.key = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("GOOGLE_CALENDAR_TOKEN_ENCRYPTION_KEY가 Base64가 아닙니다.", exception);
        }
        if (key.length != 16 && key.length != 24 && key.length != 32) {
            throw new IllegalStateException("GOOGLE_CALENDAR_TOKEN_ENCRYPTION_KEY는 16/24/32바이트여야 합니다.");
        }
    }

    public String encrypt(String value) {
        try {
            requireKey();
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH, iv));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv)
                    .put(encrypted)
                    .array());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Google Calendar 토큰을 암호화하지 못했습니다.", exception);
        }
    }

    public String decrypt(String value) {
        try {
            requireKey();
            byte[] payload = Base64.getDecoder().decode(value);
            if (payload.length <= IV_LENGTH) {
                throw new IllegalArgumentException("암호화된 토큰 길이가 유효하지 않습니다.");
            }
            byte[] iv = new byte[IV_LENGTH];
            byte[] encrypted = new byte[payload.length - IV_LENGTH];
            System.arraycopy(payload, 0, iv, 0, IV_LENGTH);
            System.arraycopy(payload, IV_LENGTH, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Google Calendar 토큰을 복호화하지 못했습니다.", exception);
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("GOOGLE_CALENDAR_TOKEN_ENCRYPTION_KEY 설정이 필요합니다.");
        }
    }
}
