package com.example.taskmanager.client;

import com.example.taskmanager.config.FeignClientConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * OpenFeign Client for Synchronous Inter-Microservice Communication with email-service.
 * Secured via FeignClientConfig RequestInterceptor passing X-Internal-Service-Key.
 */
@FeignClient(
        name = "email-service",
        url = "${app.services.email-url:https://email-service-9yg3.onrender.com}",
        configuration = FeignClientConfig.class
)
public interface EmailServiceClient {

    record RemoteSendEmailRequest(
            List<String> to,
            List<String> cc,
            List<String> bcc,
            String subject,
            String body,
            Boolean html,
            String category,
            String referenceId
    ) {}

    record RemoteSendEmailResponse(
            Long recordId,
            boolean delivered,
            String provider,
            String detail,
            Integer remainingGmailQuota,
            String externalMessageId
    ) {}

    @PostMapping("/api/email/internal/send")
    RemoteSendEmailResponse sendEmail(@RequestBody RemoteSendEmailRequest request);

    @PostMapping("/api/email/internal/inbox/sync")
    Map<String, Object> syncInbox(
            @RequestParam(defaultValue = "20") int maxResults,
            @RequestParam(defaultValue = "in:inbox") String query);

    @GetMapping("/api/email/internal/status")
    Map<String, Object> getStatus();
}
