package com.example.taskmanager.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ChatEncryptionServiceTest {

    private final ChatEncryptionService service = new ChatEncryptionService();

    @Test
    void keyDerivationUsesSha256OfUserIdAndCreatedAt() throws Exception {
        Long userId = 42L;
        Instant createdAt = Instant.parse("2026-12-09T10:15:30Z");

        byte[] derived = service.deriveKeyBytes(userId, createdAt, "alice@example.com");
        byte[] expected = MessageDigest.getInstance("SHA-256")
                .digest((userId.toString() + createdAt.toString()).getBytes(StandardCharsets.UTF_8));

        assertEquals(32, derived.length);
        assertArrayEquals(expected, derived);
    }

    @Test
    void encryptAndDecryptRoundtripWithUniqueIvAndWrongKeyIsolation() {
        Long userId = 101L;
        Instant createdAt = Instant.parse("2026-12-09T11:00:00Z");
        String secretText = "Confidential architecture proposal for Go-Seek Enterprise.";

        ChatEncryptionService.EncryptedPayload p1 = service.encrypt(secretText, userId, createdAt, "u@example.com");
        ChatEncryptionService.EncryptedPayload p2 = service.encrypt(secretText, userId, createdAt, "u@example.com");

        assertNotEquals(p1.ivBase64(), p2.ivBase64());
        assertNotEquals(p1.ciphertextBase64(), p2.ciphertextBase64());
        assertFalse(p1.ciphertextBase64().contains("Confidential"));

        String decrypted = service.decrypt(p1.ciphertextBase64(), p1.ivBase64(), userId, createdAt, "u@example.com");
        assertEquals(secretText, decrypted);

        String wrongKeyResult = service.decrypt(p1.ciphertextBase64(), p1.ivBase64(), 999L, createdAt, "other@example.com");
        assertNotEquals(secretText, wrongKeyResult);
    }
}
