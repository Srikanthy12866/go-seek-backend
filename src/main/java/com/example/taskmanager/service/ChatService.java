package com.example.taskmanager.service;

import com.example.taskmanager.client.AuthServiceClient;
import com.example.taskmanager.dto.UserDto;
import com.example.taskmanager.entity.ChatMessage;
import com.example.taskmanager.entity.ChatThread;
import com.example.taskmanager.repository.ChatMessageRepository;
import com.example.taskmanager.repository.ChatThreadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ChatService {
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatThreadRepository threadRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatEncryptionService encryptionService;
    private final EmailService emailService;
    private final AuthServiceClient authServiceClient;
    private final String portalUrl;

    public ChatService(
            ChatThreadRepository threadRepository,
            ChatMessageRepository messageRepository,
            ChatEncryptionService encryptionService,
            EmailService emailService,
            AuthServiceClient authServiceClient,
            @Value("${app.portal.url:https://srikanthy12866.github.io/srikanthy}") String portalUrl) {
        this.threadRepository = threadRepository;
        this.messageRepository = messageRepository;
        this.encryptionService = encryptionService;
        this.emailService = emailService;
        this.authServiceClient = authServiceClient;
        this.portalUrl = portalUrl;
    }

    @Transactional
    public ChatThread ensureThread(String email, String name, Long knownUserId, Instant knownCreatedAt) {
        String normalizedEmail = email.trim().toLowerCase();
        var existingOpt = threadRepository.findByParticipantEmail(normalizedEmail);
        if (existingOpt.isPresent()) {
            ChatThread existing = existingOpt.get();
            boolean changed = false;
            if ((existing.getParticipantName() == null || existing.getParticipantName().isBlank())
                    && name != null && !name.isBlank()) {
                existing.setParticipantName(name.trim());
                changed = true;
            }
            if (existing.getKeyFingerprint() == null || existing.getKeyFingerprint().isBlank()) {
                existing.setKeyFingerprint(encryptionService.computeKeyFingerprint(
                        existing.getParticipantUserId(),
                        existing.getParticipantCreatedAt(),
                        existing.getParticipantEmail()
                ));
                changed = true;
            }
            return changed ? threadRepository.save(existing) : existing;
        }

        Long resolvedUserId = knownUserId;
        Instant resolvedCreatedAt = knownCreatedAt;
        String resolvedName = name;

        if (resolvedUserId == null || resolvedCreatedAt == null) {
            try {
                UserDto remoteUser = authServiceClient.getUserByEmail(normalizedEmail);
                if (remoteUser != null) {
                    if (resolvedUserId == null) resolvedUserId = remoteUser.id();
                    if (resolvedCreatedAt == null) resolvedCreatedAt = remoteUser.createdAt();
                    if ((resolvedName == null || resolvedName.isBlank()) && remoteUser.name() != null) {
                        resolvedName = remoteUser.name();
                    }
                }
            } catch (Exception ex) {
                log.debug("Could not fetch user metadata from auth-service for {}: {}", normalizedEmail, ex.getMessage());
            }
        }

        Instant fallbackCreatedAt = resolvedCreatedAt != null ? resolvedCreatedAt : Instant.now();
        ChatThread thread = new ChatThread();
        thread.setParticipantEmail(normalizedEmail);
        thread.setParticipantName((resolvedName != null && !resolvedName.isBlank())
                ? resolvedName.trim()
                : normalizedEmail.split("@")[0]);
        thread.setParticipantUserId(resolvedUserId);
        thread.setParticipantCreatedAt(fallbackCreatedAt);
        thread.setKeyFingerprint(encryptionService.computeKeyFingerprint(
                resolvedUserId, fallbackCreatedAt, normalizedEmail));
        thread.setLastMessageAt(Instant.now());
        return threadRepository.save(thread);
    }

    @Transactional
    public Map<String, Object> getMyThreadAndMessages(String userEmail, String userName, Long userId, Instant createdAt) {
        ChatThread thread = ensureThread(userEmail, userName, userId, createdAt);
        if (thread.getUnreadByUser() > 0) {
            thread.setUnreadByUser(0);
            thread = threadRepository.save(thread);
        }
        List<Map<String, Object>> messages = loadDecryptedMessages(thread);
        return buildThreadPayload(thread, messages);
    }

    @Transactional
    public Map<String, Object> sendMessageAsUser(
            String userEmail,
            String userName,
            Long userId,
            Instant createdAt,
            String rawContent) {
        String content = validateContent(rawContent);
        ChatThread thread = ensureThread(userEmail, userName, userId, createdAt);

        ChatMessage saved = saveEncryptedMessage(
                thread,
                thread.getParticipantEmail(),
                thread.getParticipantName(),
                "USER",
                content
        );

        thread.setLastMessageAt(saved.getCreatedAt());
        thread.setUnreadByAdmin(thread.getUnreadByAdmin() + 1);
        threadRepository.save(thread);

        emailService.sendChatNotificationToBothParties(
                thread.getParticipantName(),
                thread.getParticipantEmail(),
                "USER",
                thread.getParticipantName(),
                thread.getParticipantEmail(),
                content,
                portalUrl
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", toMessageDto(saved, content));
        result.put("thread", toThreadSummary(thread));
        result.put("notifiedParties", List.of(thread.getParticipantEmail(), emailService.getRecipientEmail()));
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAllThreadsForAdmin() {
        return threadRepository.findAllByOrderByLastMessageAtDesc().stream()
                .map(this::toThreadSummary)
                .toList();
    }

    @Transactional
    public Map<String, Object> getThreadMessagesForAdmin(Long threadId) {
        ChatThread thread = threadRepository.findById(threadId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat thread not found"));
        if (thread.getUnreadByAdmin() > 0) {
            thread.setUnreadByAdmin(0);
            thread = threadRepository.save(thread);
        }
        List<Map<String, Object>> messages = loadDecryptedMessages(thread);
        return buildThreadPayload(thread, messages);
    }

    @Transactional
    public Map<String, Object> startThreadAsAdmin(String participantEmail, String participantName) {
        if (participantEmail == null || participantEmail.isBlank() || !participantEmail.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid participant email is required");
        }
        ChatThread thread = ensureThread(participantEmail, participantName, null, null);
        List<Map<String, Object>> messages = loadDecryptedMessages(thread);
        return buildThreadPayload(thread, messages);
    }

    @Transactional
    public Map<String, Object> sendMessageAsAdmin(
            Long threadId,
            String adminEmail,
            String adminName,
            String rawContent) {
        String content = validateContent(rawContent);
        ChatThread thread = threadRepository.findById(threadId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat thread not found"));

        String resolvedAdminName = (adminName != null && !adminName.isBlank()) ? adminName.trim() : "Srikanth (Admin)";
        ChatMessage saved = saveEncryptedMessage(
                thread,
                adminEmail.trim().toLowerCase(),
                resolvedAdminName,
                "ADMIN",
                content
        );

        thread.setLastMessageAt(saved.getCreatedAt());
        thread.setUnreadByUser(thread.getUnreadByUser() + 1);
        thread.setUnreadByAdmin(0);
        threadRepository.save(thread);

        emailService.sendChatNotificationToBothParties(
                resolvedAdminName,
                adminEmail.trim().toLowerCase(),
                "ADMIN",
                thread.getParticipantName(),
                thread.getParticipantEmail(),
                content,
                portalUrl
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", toMessageDto(saved, content));
        result.put("thread", toThreadSummary(thread));
        result.put("notifiedParties", List.of(thread.getParticipantEmail(), emailService.getRecipientEmail()));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getUnreadSummary(String email, boolean isAdmin) {
        if (isAdmin) {
            List<ChatThread> all = threadRepository.findAllByOrderByLastMessageAtDesc();
            int totalUnread = all.stream().mapToInt(ChatThread::getUnreadByAdmin).sum();
            long threadsWithUnread = all.stream().filter(t -> t.getUnreadByAdmin() > 0).count();
            return Map.of(
                    "unreadCount", totalUnread,
                    "threadsWithUnread", threadsWithUnread,
                    "isAdmin", true
            );
        }
        int userUnread = threadRepository.findByParticipantEmail(email.trim().toLowerCase())
                .map(ChatThread::getUnreadByUser)
                .orElse(0);
        return Map.of(
                "unreadCount", userUnread,
                "threadsWithUnread", userUnread > 0 ? 1 : 0,
                "isAdmin", false
        );
    }

    private ChatMessage saveEncryptedMessage(
            ChatThread thread,
            String senderEmail,
            String senderName,
            String senderRole,
            String plaintext) {
        ChatEncryptionService.EncryptedPayload encrypted = encryptionService.encrypt(
                plaintext,
                thread.getParticipantUserId(),
                thread.getParticipantCreatedAt(),
                thread.getParticipantEmail()
        );

        ChatMessage msg = new ChatMessage();
        msg.setThreadId(thread.getId());
        msg.setSenderEmail(senderEmail);
        msg.setSenderName(senderName);
        msg.setSenderRole(senderRole);
        msg.setEncryptedContent(encrypted.ciphertextBase64());
        msg.setIv(encrypted.ivBase64());
        msg.setEncryptionAlgorithm("AES-256-GCM/SHA256(userId+createdAt)");
        return messageRepository.save(msg);
    }

    private List<Map<String, Object>> loadDecryptedMessages(ChatThread thread) {
        return messageRepository.findByThreadIdOrderByCreatedAtAsc(thread.getId()).stream()
                .map(m -> {
                    String plain = encryptionService.decrypt(
                            m.getEncryptedContent(),
                            m.getIv(),
                            thread.getParticipantUserId(),
                            thread.getParticipantCreatedAt(),
                            thread.getParticipantEmail()
                    );
                    return toMessageDto(m, plain);
                })
                .toList();
    }

    private Map<String, Object> buildThreadPayload(ChatThread thread, List<Map<String, Object>> messages) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("thread", toThreadSummary(thread));
        payload.put("messages", messages);
        return payload;
    }

    private Map<String, Object> toThreadSummary(ChatThread t) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", t.getId());
        map.put("participantEmail", t.getParticipantEmail());
        map.put("participantName", t.getParticipantName());
        map.put("participantUserId", t.getParticipantUserId());
        map.put("participantCreatedAt", t.getParticipantCreatedAt());
        map.put("keyFingerprint", t.getKeyFingerprint());
        map.put("encryptionScheme", "AES-256-GCM · Key = SHA-256(userId + createdAt)");
        map.put("unreadByAdmin", t.getUnreadByAdmin());
        map.put("unreadByUser", t.getUnreadByUser());
        map.put("lastMessageAt", t.getLastMessageAt());
        map.put("createdAt", t.getCreatedAt());
        return map;
    }

    private Map<String, Object> toMessageDto(ChatMessage m, String decryptedContent) {
        String cipher = m.getEncryptedContent() != null ? m.getEncryptedContent() : "";
        String cipherPreview = cipher.length() > 36 ? cipher.substring(0, 36) + "…" : cipher;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", m.getId());
        map.put("threadId", m.getThreadId());
        map.put("senderEmail", m.getSenderEmail());
        map.put("senderName", m.getSenderName());
        map.put("senderRole", m.getSenderRole());
        map.put("content", decryptedContent);
        map.put("encryptedPreview", cipherPreview);
        map.put("encryptionAlgorithm", m.getEncryptionAlgorithm());
        map.put("createdAt", m.getCreatedAt());
        return map;
    }

    private static String validateContent(String raw) {
        if (raw == null || raw.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message content cannot be empty");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 4000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message cannot exceed 4000 characters");
        }
        return trimmed;
    }
}
