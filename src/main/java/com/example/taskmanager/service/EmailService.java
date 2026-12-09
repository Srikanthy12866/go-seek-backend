package com.example.taskmanager.service;

import com.example.taskmanager.entity.ContactMessage;
import com.example.taskmanager.entity.Ticket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class EmailService {
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private static final String RESEND_EMAILS_URL = "https://api.resend.com/emails";
    private static final String BREVO_EMAILS_URL = "https://api.brevo.com/v3/smtp/email";

    public record DeliveryResult(boolean delivered, String provider, String detail) {}

    private final JavaMailSender mailSender;
    private final String rawRecipientEmails;
    private final List<String> recipients;
    private final String fromEmail;
    private final String fromName;
    private final String mailPassword;
    private final String resendApiKey;
    private final String resendFrom;
    private final String brevoApiKey;
    private final String resolvedProvider;
    private final RestClient restClient;

    @Autowired
    public EmailService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${app.notification.recipient-email:srikanthy12866@gmail.com}") String recipientEmails,
            @Value("${spring.mail.username:srikanthy12866@gmail.com}") String smtpUsername,
            @Value("${spring.mail.password:}") String mailPassword,
            @Value("${app.mail.provider:auto}") String provider,
            @Value("${app.mail.from:}") String fromEmail,
            @Value("${app.mail.from-name:Go-Seek Notifications}") String fromName,
            @Value("${app.mail.resend.api-key:}") String resendApiKey,
            @Value("${app.mail.resend.from:onboarding@resend.dev}") String resendFrom,
            @Value("${app.mail.brevo.api-key:}") String brevoApiKey) {
        this(
                mailSender,
                recipientEmails,
                smtpUsername,
                mailPassword,
                provider,
                fromEmail,
                fromName,
                resendApiKey,
                resendFrom,
                brevoApiKey,
                createDefaultRestClient()
        );
    }

    EmailService(
            JavaMailSender mailSender,
            String recipientEmails,
            String smtpUsername,
            String mailPassword,
            String provider,
            String fromEmail,
            String fromName,
            String resendApiKey,
            String resendFrom,
            String brevoApiKey,
            RestClient restClient) {
        this.mailSender = mailSender;
        this.rawRecipientEmails = trimOrEmpty(recipientEmails);
        this.recipients = Arrays.stream(this.rawRecipientEmails.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        String trimmedUsername = trimOrEmpty(smtpUsername);
        String trimmedFrom = trimOrEmpty(fromEmail);
        this.fromEmail = trimmedFrom.isBlank() ? trimmedUsername : trimmedFrom;
        String trimmedFromName = trimOrEmpty(fromName);
        this.fromName = trimmedFromName.isBlank() ? "Go-Seek Notifications" : trimmedFromName;
        this.mailPassword = trimOrEmpty(mailPassword);
        this.resendApiKey = trimOrEmpty(resendApiKey);
        String trimmedResendFrom = trimOrEmpty(resendFrom);
        this.resendFrom = trimmedResendFrom.isBlank() ? "onboarding@resend.dev" : trimmedResendFrom;
        this.brevoApiKey = trimOrEmpty(brevoApiKey);
        this.restClient = restClient;
        this.resolvedProvider = resolveProvider(trimOrEmpty(provider));

        log.info("Email notifications provider={} recipients={}", this.resolvedProvider, this.recipients);
    }

    private static RestClient createDefaultRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        return RestClient.builder().requestFactory(factory).build();
    }

    private String resolveProvider(String configuredProvider) {
        String normalized = configuredProvider.isBlank()
                ? "auto"
                : configuredProvider.toLowerCase(Locale.ROOT);

        return switch (normalized) {
            case "auto" -> {
                if (!resendApiKey.isBlank()) {
                    yield "resend";
                }
                if (!brevoApiKey.isBlank()) {
                    yield "brevo";
                }
                if (mailSender != null && !mailPassword.isBlank()) {
                    yield "smtp";
                }
                yield "none";
            }
            case "resend" -> {
                if (resendApiKey.isBlank()) {
                    log.warn("MAIL_PROVIDER=resend is set, but RESEND_API_KEY is missing.");
                    yield "none";
                }
                yield "resend";
            }
            case "brevo" -> {
                if (brevoApiKey.isBlank()) {
                    log.warn("MAIL_PROVIDER=brevo is set, but BREVO_API_KEY is missing.");
                    yield "none";
                }
                yield "brevo";
            }
            case "smtp" -> {
                if (mailSender == null || mailPassword.isBlank()) {
                    log.warn("MAIL_PROVIDER=smtp is set, but MAIL_PASSWORD or JavaMailSender is missing.");
                    yield "none";
                }
                yield "smtp";
            }
            default -> {
                log.warn("Unknown MAIL_PROVIDER='{}'; email delivery disabled.", configuredProvider);
                yield "none";
            }
        };
    }

    public boolean isSmtpConfigured() {
        return mailSender != null && !mailPassword.isBlank();
    }

    public boolean isEmailConfigured() {
        return !"none".equals(resolvedProvider);
    }

    public String getProvider() {
        return resolvedProvider;
    }

    public String getRecipientEmail() {
        return rawRecipientEmails;
    }

    public String getFromEmail() {
        return fromEmail;
    }

    @Async
    public void sendContactNotification(ContactMessage msg) {
        String subject = "[Portfolio Contact] New message from " + msg.getName();
        String body = String.format(
                """
                You have received a new contact inquiry from your portfolio!

                From: %s
                Email: %s
                Subject: %s
                Received At: %s

                Message:
                --------------------------------------------------
                %s
                --------------------------------------------------
                """,
                msg.getName(),
                msg.getEmail(),
                msg.getSubject() != null ? msg.getSubject() : "General Inquiry",
                msg.getCreatedAt(),
                msg.getMessage()
        );

        deliverEmail(subject, body, msg.getEmail());
    }

    @Async
    public void sendTicketNotification(Ticket ticket) {
        String subject = String.format("[%s Issue Ticket %s] %s",
                ticket.getAppSource(), ticket.getTicketCode(), ticket.getTitle());

        String body = String.format(
                """
                A new issue ticket has been reported!

                Ticket Code: %s
                App Source:  %s
                Title:       %s
                Priority:    %s
                Reported By: %s (%s)
                Reported At: %s

                Description:
                --------------------------------------------------
                %s
                --------------------------------------------------

                System / Diagnostics Context:
                %s
                """,
                ticket.getTicketCode(),
                ticket.getAppSource(),
                ticket.getTitle(),
                ticket.getPriority(),
                ticket.getUserName() != null ? ticket.getUserName() : "Anonymous",
                ticket.getUserEmail(),
                ticket.getCreatedAt(),
                ticket.getDescription(),
                ticket.getSystemInfo() != null && !ticket.getSystemInfo().isBlank()
                        ? ticket.getSystemInfo() : "None provided"
        );

        deliverEmail(subject, body, ticket.getUserEmail());
    }

    public DeliveryResult sendTestNotification(String requestedBy) {
        String caller = (requestedBy != null && !requestedBy.isBlank()) ? requestedBy : "admin";
        String body = String.format(
                """
                This is a test notification from go-seek-backend.

                Requested By: %s
                Provider:     %s
                Recipients:   %s
                Timestamp:    %s
                """,
                caller,
                resolvedProvider,
                recipients,
                Instant.now()
        );
        return deliverEmail("[Go-Seek] Test notification", body, caller);
    }

    private DeliveryResult deliverEmail(String subject, String content, String replyTo) {
        log.info("Preparing to send email via {} to {}: {}", resolvedProvider, recipients, subject);

        if (recipients.isEmpty()) {
            log.warn("No notification recipient emails configured.");
            return new DeliveryResult(false, resolvedProvider, "no recipients");
        }

        if ("none".equals(resolvedProvider)) {
            log.warn("Email notifications are not configured. Set RESEND_API_KEY or BREVO_API_KEY (Render free tier blocks SMTP). Logging notification payload locally instead:");
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, "none", "not configured");
        }

        try {
            switch (resolvedProvider) {
                case "resend" -> sendViaResend(subject, content, replyTo);
                case "brevo" -> sendViaBrevo(subject, content, replyTo);
                case "smtp" -> sendViaSmtp(subject, content, replyTo);
                default -> throw new IllegalStateException("Unsupported provider: " + resolvedProvider);
            }
            log.info("Email dispatched via {} to {}", resolvedProvider, recipients);
            return new DeliveryResult(true, resolvedProvider, "sent");
        } catch (RestClientResponseException ex) {
            String responseBody = truncate(ex.getResponseBodyAsString(), 500);
            log.error("Failed to send email via {} (HTTP {}): {}", resolvedProvider, ex.getStatusCode().value(), responseBody);
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, resolvedProvider, "HTTP " + ex.getStatusCode().value());
        } catch (Exception ex) {
            log.error("Failed to send email via {} ({}), logging content locally:", resolvedProvider, ex.getMessage());
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, resolvedProvider, ex.getMessage() != null ? ex.getMessage() : "delivery failed");
        }
    }

    private void sendViaResend(String subject, String content, String replyTo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", fromName + " <" + resendFrom + ">");
        payload.put("to", recipients);
        payload.put("subject", subject);
        payload.put("text", content);
        if (isValidReplyTo(replyTo)) {
            payload.put("reply_to", replyTo.trim());
        }

        restClient.post()
                .uri(RESEND_EMAILS_URL)
                .header("Authorization", "Bearer " + resendApiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }

    private void sendViaBrevo(String subject, String content, String replyTo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sender", Map.of("name", fromName, "email", fromEmail));
        payload.put("to", recipients.stream().map(email -> Map.of("email", email)).toList());
        payload.put("subject", subject);
        payload.put("textContent", content);
        if (isValidReplyTo(replyTo)) {
            payload.put("replyTo", Map.of("email", replyTo.trim()));
        }

        restClient.post()
                .uri(BREVO_EMAILS_URL)
                .header("api-key", brevoApiKey)
                .header("accept", MediaType.APPLICATION_JSON_VALUE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }

    private void sendViaSmtp(String subject, String content, String replyTo) {
        SimpleMailMessage mailMessage = new SimpleMailMessage();
        mailMessage.setTo(recipients.toArray(String[]::new));
        mailMessage.setFrom(fromEmail);
        if (isValidReplyTo(replyTo)) {
            mailMessage.setReplyTo(replyTo.trim());
        }
        mailMessage.setSubject(subject);
        mailMessage.setText(content);
        mailSender.send(mailMessage);
    }

    private static boolean isValidReplyTo(String replyTo) {
        if (replyTo == null) return false;
        String trimmed = replyTo.trim();
        return !trimmed.isBlank() && trimmed.contains("@") && !trimmed.chars().anyMatch(Character::isWhitespace);
    }

    private static String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) return text == null ? "" : text;
        return text.substring(0, maxLen) + "...";
    }
}
