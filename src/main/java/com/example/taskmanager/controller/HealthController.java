package com.example.taskmanager.controller;

import com.example.taskmanager.service.EmailService;
import com.example.taskmanager.service.InterServiceHealthCheckService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    @Value("${app.notification.recipient-email:srikanthy12866@gmail.com}")
    private String notifyEmail;

    private final InterServiceHealthCheckService healthCheckService;
    private final EmailService emailService;

    public HealthController(
            InterServiceHealthCheckService healthCheckService,
            EmailService emailService) {
        this.healthCheckService = healthCheckService;
        this.emailService = emailService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.ofEntries(
                Map.entry("status", "UP"),
                Map.entry("service", "go-seek-backend"),
                Map.entry("port", 8082),
                Map.entry("database", "app_db"),
                Map.entry("notificationTarget", notifyEmail),
                Map.entry("emailConfigured", emailService.isEmailConfigured()),
                Map.entry("emailProvider", emailService.getProvider()),
                Map.entry("smtpConfigured", emailService.isSmtpConfigured()),
                Map.entry("smtpSender", emailService.getFromEmail()),
                Map.entry("peerHealth", Map.of(
                        "target", "auth-service",
                        "status", healthCheckService.getPeerStatus(),
                        "lastChecked", healthCheckService.getLastCheckedTime()
                )),
                Map.entry("timestamp", System.currentTimeMillis())
        );
    }
}
