package com.example.taskmanager.service;

import com.example.taskmanager.client.AuthServiceClient;
import com.example.taskmanager.dto.ContactRequest;
import com.example.taskmanager.dto.ContactResponse;
import com.example.taskmanager.dto.ProvisionUserRequest;
import com.example.taskmanager.dto.ProvisionUserResponse;
import com.example.taskmanager.entity.ChatThread;
import com.example.taskmanager.entity.ContactMessage;
import com.example.taskmanager.repository.ContactMessageRepository;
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
public class ContactService {
    private static final Logger log = LoggerFactory.getLogger(ContactService.class);

    private final ContactMessageRepository contactMessageRepository;
    private final EmailService emailService;
    private final AuthServiceClient authServiceClient;
    private final ChatService chatService;
    private final String portalUrl;

    public ContactService(
            ContactMessageRepository contactMessageRepository,
            EmailService emailService,
            AuthServiceClient authServiceClient,
            ChatService chatService,
            @Value("${app.portal.url:https://srikanthy12866.github.io/srikanthy}") String portalUrl) {
        this.contactMessageRepository = contactMessageRepository;
        this.emailService = emailService;
        this.authServiceClient = authServiceClient;
        this.chatService = chatService;
        this.portalUrl = portalUrl;
    }

    @Transactional
    public ContactResponse submitContact(ContactRequest request) {
        ContactMessage msg = new ContactMessage();
        msg.setName(request.name().trim());
        msg.setEmail(request.email().trim().toLowerCase());
        msg.setSubject(request.subject() != null ? request.subject().trim() : "Portfolio Contact");
        msg.setMessage(request.message().trim());
        msg.setStatus("PENDING");

        ContactMessage saved = contactMessageRepository.save(msg);

        // Async notify via email to srikanthy12866@gmail.com
        try {
            emailService.sendContactNotification(saved);
        } catch (Exception e) {
            // Non-blocking
        }

        return ContactResponse.from(saved, "RECEIVED");
    }

    @Transactional(readOnly = true)
    public List<ContactMessage> getAllMessages() {
        return contactMessageRepository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Admin "Add / Accept" action on a contact inquiry:
     * 1. Checks auth-service and provisions an account ONLY if the user does not already exist.
     * 2. Sends Proposal Accepted email (includes credentials ONLY if newly created; omits credentials if already registered).
     * 3. Initializes an encrypted ChatThread so the user and admin can chat immediately.
     */
    @Transactional
    public Map<String, Object> acceptInquiry(Long id, String adminEmail) {
        ContactMessage msg = contactMessageRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact inquiry not found"));

        ProvisionUserResponse provisioned;
        try {
            provisioned = authServiceClient.provisionUser(new ProvisionUserRequest(msg.getName(), msg.getEmail()));
        } catch (Exception ex) {
            log.error("Failed to provision/check user {} in auth-service: {}", msg.getEmail(), ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to verify or provision user account in auth-service. Please retry shortly."
            );
        }

        boolean userCreated = provisioned != null && provisioned.created();
        String tempPassword = userCreated ? provisioned.temporaryPassword() : null;
        Long userId = (provisioned != null && provisioned.user() != null) ? provisioned.user().id() : null;
        Instant userCreatedAt = (provisioned != null && provisioned.user() != null) ? provisioned.user().createdAt() : null;

        msg.setStatus("ACCEPTED");
        msg.setReviewedAt(Instant.now());
        msg.setReviewedBy(adminEmail != null ? adminEmail.trim().toLowerCase() : "admin");
        msg.setUserCreated(userCreated);
        ContactMessage saved = contactMessageRepository.save(msg);

        ChatThread thread = chatService.ensureThread(saved.getEmail(), saved.getName(), userId, userCreatedAt);

        EmailService.DeliveryResult mailResult = emailService.sendProposalAcceptedEmail(
                saved,
                userCreated,
                tempPassword,
                portalUrl
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("contact", saved);
        response.put("action", "ACCEPTED");
        response.put("userCreated", userCreated);
        response.put("credentialsShared", userCreated && tempPassword != null);
        response.put("threadId", thread.getId());
        response.put("emailDelivered", mailResult.delivered());
        response.put("emailProvider", mailResult.provider());
        response.put("emailDetail", mailResult.detail());
        return response;
    }

    /**
     * Admin "Remove / Reject" action on a contact inquiry:
     * Sends a polite, generic offer rejection email and removes the inquiry from active records.
     */
    @Transactional
    public Map<String, Object> rejectAndRemoveInquiry(Long id, String adminEmail) {
        ContactMessage msg = contactMessageRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact inquiry not found"));

        EmailService.DeliveryResult mailResult = emailService.sendProposalRejectedEmail(msg);
        contactMessageRepository.delete(msg);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("removed", true);
        response.put("id", id);
        response.put("email", msg.getEmail());
        response.put("action", "REJECTED");
        response.put("reviewedBy", adminEmail);
        response.put("emailDelivered", mailResult.delivered());
        response.put("emailProvider", mailResult.provider());
        response.put("emailDetail", mailResult.detail());
        return response;
    }
}
