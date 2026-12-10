package com.example.taskmanager.service;

import com.example.taskmanager.entity.Grievance;
import com.example.taskmanager.repository.GrievanceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class GrievanceService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final GrievanceRepository grievanceRepository;
    private final EmailService emailService;

    public GrievanceService(GrievanceRepository grievanceRepository, EmailService emailService) {
        this.grievanceRepository = grievanceRepository;
        this.emailService = emailService;
    }

    @Transactional
    public Grievance createGrievance(
            String userName,
            String userEmail,
            String category,
            String subject,
            String description,
            String locationInfo,
            String ipDetails,
            String systemDetails) {
        if (userEmail == null || userEmail.isBlank() || !userEmail.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid email address is required to file a grievance.");
        }
        if (subject == null || subject.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grievance subject is required.");
        }
        if (description == null || description.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grievance description is required.");
        }

        String normalizedEmail = userEmail.trim().toLowerCase();
        String resolvedName = (userName != null && !userName.trim().isBlank())
                ? userName.trim()
                : normalizedEmail.split("@")[0];

        Grievance g = new Grievance();
        g.setGrievanceCode(generateCode());
        g.setUserName(resolvedName);
        g.setUserEmail(normalizedEmail);
        g.setCategory((category != null && !category.trim().isBlank()) ? category.trim() : "General");
        g.setSubject(subject.trim());
        g.setDescription(description.trim());
        g.setLocationInfo(locationInfo != null ? truncate(locationInfo.trim(), 490) : null);
        g.setIpDetails(ipDetails != null ? truncate(ipDetails.trim(), 490) : null);
        g.setSystemDetails(systemDetails != null ? truncate(systemDetails.trim(), 2000) : null);
        g.setStatus("OPEN");

        return grievanceRepository.save(g);
    }

    private static String truncate(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }

    @Transactional(readOnly = true)
    public List<Grievance> getMyGrievances(String email) {
        if (email == null || email.isBlank()) {
            return List.of();
        }
        return grievanceRepository.findByUserEmailIgnoreCaseOrderByCreatedAtDesc(email.trim().toLowerCase());
    }

    @Transactional(readOnly = true)
    public List<Grievance> getAllGrievancesForAdmin() {
        return grievanceRepository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Submits the Admin's reply to a grievance, automatically closes the grievance,
     * and dispatches the reply via email to the user who filed it.
     */
    @Transactional
    public Map<String, Object> replyAndCloseGrievance(Long id, String replyMessage, String adminEmail) {
        if (replyMessage == null || replyMessage.trim().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reply message cannot be empty.");
        }

        Grievance grievance = grievanceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grievance not found."));

        if ("CLOSED".equalsIgnoreCase(grievance.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This grievance has already been replied to and closed.");
        }

        grievance.setAdminReply(replyMessage.trim());
        grievance.setRepliedByEmail(adminEmail != null ? adminEmail.trim().toLowerCase() : "admin");
        grievance.setRepliedAt(Instant.now());
        grievance.setStatus("CLOSED");

        Grievance saved = grievanceRepository.save(grievance);
        EmailService.DeliveryResult emailResult = emailService.sendGrievanceReplyEmail(saved);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("grievance", saved);
        response.put("status", saved.getStatus());
        response.put("emailDelivered", emailResult.delivered());
        response.put("emailProvider", emailResult.provider());
        response.put("emailDetail", emailResult.detail());
        return response;
    }

    private static String generateCode() {
        int num = 100000 + RANDOM.nextInt(900000);
        return "GRV-" + num;
    }
}
