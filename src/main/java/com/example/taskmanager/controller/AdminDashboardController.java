package com.example.taskmanager.controller;

import com.example.taskmanager.dto.TicketResponse;
import com.example.taskmanager.entity.ContactMessage;
import com.example.taskmanager.entity.Ticket;
import com.example.taskmanager.repository.ContactMessageRepository;
import com.example.taskmanager.repository.TicketRepository;
import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.service.EmailService;
import com.example.taskmanager.service.InterServiceHealthCheckService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.example.taskmanager.security.AuthGuard.hasAuthority;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private final TicketRepository ticketRepository;
    private final ContactMessageRepository contactMessageRepository;
    private final EmailService emailService;
    private final InterServiceHealthCheckService healthCheckService;
    private final List<String> configuredAdminEmails;
    private final String authServiceUrl;

    public AdminDashboardController(
            TicketRepository ticketRepository,
            ContactMessageRepository contactMessageRepository,
            EmailService emailService,
            InterServiceHealthCheckService healthCheckService,
            @Value("${app.security.admin-emails:srikanthy12866@gmail.com,sonicc12866@gmail.com}") String adminEmailsCsv,
            @Value("${app.services.auth-url:https://auth-service-v3f4.onrender.com}") String authServiceUrl) {
        this.ticketRepository = ticketRepository;
        this.contactMessageRepository = contactMessageRepository;
        this.emailService = emailService;
        this.healthCheckService = healthCheckService;
        this.configuredAdminEmails = Arrays.stream(adminEmailsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(String::toLowerCase)
                .sorted()
                .toList();
        this.authServiceUrl = authServiceUrl;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> getDashboard(Authentication authentication) {
        hasAuthority(AppAuth.ADMIN_DASHBOARD);
        List<Ticket> allTickets = ticketRepository.findAllByOrderByCreatedAtDesc();
        List<ContactMessage> allContacts = contactMessageRepository.findAllByOrderByCreatedAtDesc();

        long totalTickets = allTickets.size();
        long openTickets = countByStatus(allTickets, "OPEN");
        long inProgressTickets = countByStatus(allTickets, "IN_PROGRESS");
        long resolvedTickets = countByStatus(allTickets, "RESOLVED");
        long closedTickets = countByStatus(allTickets, "CLOSED");
        long highlightedCount = allTickets.stream().filter(Ticket::isHighlighted).count();
        double resolutionRate = totalTickets == 0
                ? 0.0
                : Math.round(((resolvedTickets + closedTickets) * 1000.0) / totalTickets) / 10.0;

        Map<String, Long> bySource = new LinkedHashMap<>();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        byStatus.put("OPEN", openTickets);
        byStatus.put("IN_PROGRESS", inProgressTickets);
        byStatus.put("RESOLVED", resolvedTickets);
        byStatus.put("CLOSED", closedTickets);

        Map<String, Long> byPriority = new LinkedHashMap<>();
        byPriority.put("CRITICAL", 0L);
        byPriority.put("HIGH", 0L);
        byPriority.put("MEDIUM", 0L);
        byPriority.put("LOW", 0L);

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        Map<LocalDate, Long> dailyCounts = new LinkedHashMap<>();
        for (int i = 6; i >= 0; i--) {
            dailyCounts.put(todayUtc.minusDays(i), 0L);
        }

        for (Ticket t : allTickets) {
            String src = (t.getAppSource() == null || t.getAppSource().isBlank()) ? "Unknown" : t.getAppSource().trim();
            bySource.merge(src, 1L, Long::sum);

            String prio = (t.getPriority() == null || t.getPriority().isBlank()) ? "MEDIUM" : t.getPriority().trim().toUpperCase();
            byPriority.merge(prio, 1L, Long::sum);

            if (t.getCreatedAt() != null) {
                LocalDate createdDay = t.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
                if (dailyCounts.containsKey(createdDay)) {
                    dailyCounts.put(createdDay, dailyCounts.get(createdDay) + 1L);
                }
            }
        }

        List<Map<String, Object>> last7Days = new ArrayList<>();
        for (Map.Entry<LocalDate, Long> entry : dailyCounts.entrySet()) {
            last7Days.add(Map.of(
                    "date", entry.getKey().toString(),
                    "count", entry.getValue()
            ));
        }

        List<TicketResponse> highlightedTickets = allTickets.stream()
                .filter(Ticket::isHighlighted)
                .map(TicketResponse::from)
                .toList();

        List<ContactMessage> recentContacts = allContacts.stream().limit(25).toList();

        List<Map<String, Object>> applications = List.of(
                Map.of(
                        "name", "Go-Seek Desktop",
                        "type", "Electron + React Telemetry Client",
                        "sourceKey", "Go-Seek",
                        "ticketCount", bySource.getOrDefault("Go-Seek", 0L),
                        "status", "ACTIVE"
                ),
                Map.of(
                        "name", "Srikanth Portfolio Web",
                        "type", "React + Vite Web Application",
                        "sourceKey", "Portfolio",
                        "ticketCount", bySource.getOrDefault("Portfolio", 0L),
                        "status", "ACTIVE"
                ),
                Map.of(
                        "name", "go-seek-backend",
                        "type", "Spring Boot 3 Ticketing & Notification API",
                        "sourceKey", "Backend",
                        "ticketCount", totalTickets,
                        "status", "UP"
                ),
                Map.of(
                        "name", "auth-service",
                        "type", "Spring Boot 3 JWT & Refresh Rotation Identity Service",
                        "sourceKey", "Auth",
                        "ticketCount", 0L,
                        "status", healthCheckService.getPeerStatus()
                )
        );

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalTickets", totalTickets);
        summary.put("openTickets", openTickets);
        summary.put("inProgressTickets", inProgressTickets);
        summary.put("resolvedTickets", resolvedTickets);
        summary.put("closedTickets", closedTickets);
        summary.put("highlightedTickets", highlightedCount);
        summary.put("totalContacts", allContacts.size());
        summary.put("resolutionRate", resolutionRate);

        Map<String, Object> breakdowns = new LinkedHashMap<>();
        breakdowns.put("bySource", bySource);
        breakdowns.put("byStatus", byStatus);
        breakdowns.put("byPriority", byPriority);
        breakdowns.put("last7Days", last7Days);

        Map<String, Object> systemHealth = new LinkedHashMap<>();
        systemHealth.put("service", "go-seek-backend");
        systemHealth.put("database", "app_db");
        systemHealth.put("emailConfigured", emailService.isEmailConfigured());
        systemHealth.put("emailProvider", emailService.getProvider());
        systemHealth.put("smtpConfigured", emailService.isSmtpConfigured());
        systemHealth.put("notificationTarget", emailService.getRecipientEmail());
        systemHealth.put("authServiceUrl", authServiceUrl);
        systemHealth.put("peerHealth", Map.of(
                "target", "auth-service",
                "status", healthCheckService.getPeerStatus(),
                "lastChecked", healthCheckService.getLastCheckedTime()
        ));

        List<String> allAuthorities = authentication != null
                ? authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().toList()
                : List.of();
        List<String> roles = allAuthorities.stream().filter(a -> a.startsWith("ROLE_")).toList();
        List<String> assetAccess = allAuthorities.stream().filter(a -> a.startsWith("asset:")).toList();
        boolean hasAdminAccess = roles.contains("ROLE_ADMIN") || assetAccess.stream().anyMatch(a -> a.contains(":admin"));
        boolean hasClientAccess = roles.contains("ROLE_CLIENT") || assetAccess.stream().anyMatch(a -> a.endsWith(":client"));

        Map<String, Object> accessDetails = new LinkedHashMap<>();
        accessDetails.put("adminEmail", authentication != null ? authentication.getName() : "");
        accessDetails.put("roles", roles);
        accessDetails.put("assetAccess", assetAccess);
        accessDetails.put("permissions", assetAccess);
        accessDetails.put("hasAdminAccess", hasAdminAccess);
        accessDetails.put("hasClientAccess", hasClientAccess);
        accessDetails.put("availableAssets", com.example.taskmanager.security.AssetAccessPermissions.ALL_ASSETS);
        accessDetails.put("configuredAdminEmails", configuredAdminEmails);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("summary", summary);
        response.put("breakdowns", breakdowns);
        response.put("highlightedTickets", highlightedTickets);
        response.put("recentContacts", recentContacts);
        response.put("applications", applications);
        response.put("systemHealth", systemHealth);
        response.put("accessDetails", accessDetails);
        response.put("timestamp", Instant.now());
        return response;
    }

    private long countByStatus(List<Ticket> tickets, String status) {
        return tickets.stream()
                .filter(t -> status.equalsIgnoreCase(t.getStatus()))
                .count();
    }
}
