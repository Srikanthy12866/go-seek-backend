package com.example.taskmanager.controller;

import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.service.EmailService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.example.taskmanager.security.AuthGuard.hasAuthority;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/notifications")
public class NotificationAdminController {

    private final EmailService emailService;

    public NotificationAdminController(EmailService emailService) {
        this.emailService = emailService;
    }

    @PostMapping("/test")
    public ResponseEntity<Map<String, Object>> sendTestNotification(Authentication authentication) {
        hasAuthority(AppAuth.ADMIN_NOTIFICATIONS);
        String caller = authentication != null ? authentication.getName() : "admin";
        EmailService.DeliveryResult result = emailService.sendTestNotification(caller);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("delivered", result.delivered());
        body.put("provider", result.provider());
        body.put("detail", result.detail());
        body.put("recipients", emailService.getRecipientEmail());

        HttpStatus status = result.delivered() ? HttpStatus.OK : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).body(body);
    }
}
