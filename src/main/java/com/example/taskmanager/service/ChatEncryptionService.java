package com.example.taskmanager.service;

import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Encrypts and decrypts chat messages using AES-256-GCM with a per-user key
 * derived from SHA-256(userId + createdAt).
 */
@Service
public class ChatEncryptionService {
    private static final String CIPHER_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record EncryptedPayload(String ciphertextBase64, String ivBase64) {}

    /**
     * Derives the 256-bit encryption key as SHA-256(userId + createdAt).
     * When userId is present, concatenates userId + ISO-8601 createdAt timestamp.
     * Falls back deterministically to participantEmail + fallbackCreatedAt if userId is unavailable.
     */
    public byte[] deriveKeyBytes(Long userId, Instant createdAt, String fallbackEmail) {
        String keyMaterial;
        if (userId != null) {
            keyMaterial = userId.toString() + (createdAt != null ? createdAt.toString() : "");
        } else {
            keyMaterial = (fallbackEmail != null ? fallbackEmail.trim().toLowerCase() : "unknown")
                    + (createdAt != null ? createdAt.toString() : "");
        }
        return sha256(keyMaterial.getBytes(StandardCharsets.UTF_8));
    }

    public String computeKeyFingerprint(Long userId, Instant createdAt, String fallbackEmail) {
        byte[] derivedKey = deriveKeyBytes(userId, createdAt, fallbackEmail);
        byte[] fingerprintHash = sha256(derivedKey);
        return HexFormat.of().formatHex(fingerprintHash).substring(0, 16).toUpperCase();
    }

    public EncryptedPayload encrypt(String plaintext, Long userId, Instant createdAt, String fallbackEmail) {
        try {
            byte[] keyBytes = deriveKeyBytes(userId, createdAt, fallbackEmail);
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            return new EncryptedPayload(
                    Base64.getEncoder().encodeToString(ciphertext),
                    Base64.getEncoder().encodeToString(iv)
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt chat message", ex);
        }
    }

    public String decrypt(String ciphertextBase64, String ivBase64, Long userId, Instant createdAt, String fallbackEmail) {
        try {
            byte[] keyBytes = deriveKeyBytes(userId, createdAt, fallbackEmail);
            byte[] iv = Base64.getDecoder().decode(ivBase64);
            byte[] ciphertext = Base64.getDecoder().decode(ciphertextBase64);

            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plainBytes = cipher.doFinal(ciphertext);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "[Encrypted message — unable to decrypt with current key]";
        }
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
