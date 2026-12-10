package com.example.taskmanager.controller;

import com.example.taskmanager.repository.ChatMessageRepository;
import com.example.taskmanager.repository.ChatThreadRepository;
import com.example.taskmanager.repository.ContactMessageRepository;
import com.example.taskmanager.repository.GrievanceRepository;
import com.example.taskmanager.repository.TaskRepository;
import com.example.taskmanager.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Internal inter-service endpoint invoked by auth-service when a user deletes their account & data.
 * Protected by constant-time X-Internal-Service-Key verification.
 */
@RestController
@RequestMapping("/api/internal/user-data")
public class InternalUserDataController {
    private static final Logger log = LoggerFactory.getLogger(InternalUserDataController.class);

    private final ChatThreadRepository chatThreadRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final TicketRepository ticketRepository;
    private final ContactMessageRepository contactMessageRepository;
    private final GrievanceRepository grievanceRepository;
    private final TaskRepository taskRepository;
    private final String expectedInternalKey;

    public InternalUserDataController(
            ChatThreadRepository chatThreadRepository,
            ChatMessageRepository chatMessageRepository,
            TicketRepository ticketRepository,
            ContactMessageRepository contactMessageRepository,
            GrievanceRepository grievanceRepository,
            TaskRepository taskRepository,
            @Value("${app.services.internal-key:gs-internal-secret-token-987654321}") String expectedInternalKey) {
        this.chatThreadRepository = chatThreadRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.ticketRepository = ticketRepository;
        this.contactMessageRepository = contactMessageRepository;
        this.grievanceRepository = grievanceRepository;
        this.taskRepository = taskRepository;
        this.expectedInternalKey = expectedInternalKey;
    }

    @DeleteMapping("/{email}")
    @Transactional
    public Map<String, Object> purgeUserData(
            @PathVariable String email,
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalKey) {
        requireInternalKey(internalKey);
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid email is required.");
        }

        String normalizedEmail = email.trim().toLowerCase();
        int threadsRemoved = 0;

        var threadOpt = chatThreadRepository.findByParticipantEmailIgnoreCase(normalizedEmail);
        if (threadOpt.isPresent()) {
            chatMessageRepository.deleteByThreadId(threadOpt.get().getId());
            chatThreadRepository.delete(threadOpt.get());
            chatThreadRepository.flush();
            threadsRemoved = 1;
        }
        chatMessageRepository.deleteBySenderEmailIgnoreCase(normalizedEmail);
        chatMessageRepository.flush();

        long ticketsRemoved = ticketRepository.deleteByUserEmailIgnoreCase(normalizedEmail);
        long contactsRemoved = contactMessageRepository.deleteByEmailIgnoreCase(normalizedEmail);
        long grievancesRemoved = grievanceRepository.deleteByUserEmailIgnoreCase(normalizedEmail);
        long tasksRemoved = taskRepository.deleteByOwnerEmailIgnoreCase(normalizedEmail);

        log.info("Purged backend data for deregistered user {}: threads={}, tickets={}, contacts={}, grievances={}, tasks={}",
                normalizedEmail, threadsRemoved, ticketsRemoved, contactsRemoved, grievancesRemoved, tasksRemoved);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("purged", true);
        summary.put("email", normalizedEmail);
        summary.put("chatThreadsRemoved", threadsRemoved);
        summary.put("ticketsRemoved", ticketsRemoved);
        summary.put("contactsRemoved", contactsRemoved);
        summary.put("grievancesRemoved", grievancesRemoved);
        summary.put("tasksRemoved", tasksRemoved);
        return summary;
    }

    private void requireInternalKey(String internalKey) {
        if (internalKey == null || !MessageDigest.isEqual(
                expectedInternalKey.getBytes(StandardCharsets.UTF_8),
                internalKey.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied: Missing or invalid internal service key");
        }
    }
}
