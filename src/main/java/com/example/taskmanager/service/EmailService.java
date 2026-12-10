package com.example.taskmanager.service;

import com.example.taskmanager.client.EmailServiceClient;
import com.example.taskmanager.entity.ContactMessage;
import com.example.taskmanager.entity.Grievance;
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

    public record DeliveryResult(boolean delivered, String provider, String detail) {
    }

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

    @Autowired(required = false)
    private EmailServiceClient emailServiceClient;

    @Value("${app.services.email-url:}")
    private String emailServiceUrl = "";

    @Value("${app.services.email-enabled:true}")
    private boolean emailServiceEnabled = true;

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
                createDefaultRestClient());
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

    public boolean isRemoteEmailServiceConfigured() {
        return emailServiceEnabled && emailServiceClient != null && emailServiceUrl != null
                && !emailServiceUrl.isBlank();
    }

    public boolean isEmailConfigured() {
        return isRemoteEmailServiceConfigured() || !"none".equals(resolvedProvider);
    }

    public String getProvider() {
        return isRemoteEmailServiceConfigured() ? "email-service" : resolvedProvider;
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
                msg.getMessage());

        deliverEmail(subject, body, msg.getEmail());
    }

    /**
     * Rule: Notify Admin when an OPEN / IN_PROGRESS ticket crosses 2 days (48h)
     * without resolution.
     */
    @Async
    public void sendTicketOverdueAdminNotification(Ticket ticket) {
        String subject = String.format("[Overdue > 2 Days] %s Issue Ticket %s: %s",
                ticket.getAppSource(), ticket.getTicketCode(), ticket.getTitle());
        String content = String.format("""
                An issue ticket has remained unresolved for more than 2 days!

                Ticket Code: %s
                App Source:  %s
                Title:       %s
                Status:      %s
                Priority:    %s
                Reported By: %s (%s)
                Created At:  %s

                Description:
                --------------------------------------------------
                %s
                --------------------------------------------------
                """,
                ticket.getTicketCode(),
                ticket.getAppSource(),
                ticket.getTitle(),
                ticket.getStatus(),
                ticket.getPriority(),
                ticket.getUserName(),
                ticket.getUserEmail(),
                ticket.getCreatedAt(),
                ticket.getDescription());
        deliverEmail(subject, content, ticket.getUserEmail());
    }

    /**
     * Rule: Notify the ticket reporter when their ticket is marked RESOLVED or
     * CLOSED.
     */
    @Async
    public void sendTicketResolvedOrClosedNotification(Ticket ticket) {
        if (ticket.getUserEmail() == null || !ticket.getUserEmail().contains("@")) {
            return;
        }
        String statusLabel = ticket.getStatus();
        String subject = String.format("[%s Ticket %s] Status Updated: %s",
                ticket.getAppSource(), ticket.getTicketCode(), statusLabel);
        String versionLine = (ticket.getResolvedVersion() != null && !ticket.getResolvedVersion().isBlank())
                ? "\nResolved Version: " + ticket.getResolvedVersion()
                : "";
        String content = String.format("""
                Hello %s,

                Your issue ticket has been marked as %s.

                Ticket Code: %s
                App Source:  %s
                Title:       %s
                Status:      %s%s

                Thank you for reporting this issue and helping improve the application.

                Best regards,
                Srikanth Yepalagunta
                """,
                ticket.getUserName() != null && !ticket.getUserName().isBlank() ? ticket.getUserName() : "there",
                statusLabel,
                ticket.getTicketCode(),
                ticket.getAppSource(),
                ticket.getTitle(),
                statusLabel,
                versionLine);
        deliverEmail(List.of(ticket.getUserEmail().trim()), subject, content, fromEmail);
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
                        ? ticket.getSystemInfo()
                        : "None provided");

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
                Instant.now());
        return deliverEmail("[Go-Seek] Test notification", body, caller);
    }

    public DeliveryResult sendDirectEmail(String toEmail, String subject, String content, String replyTo) {
        if (toEmail == null || toEmail.isBlank()) {
            return new DeliveryResult(false, resolvedProvider, "no recipient");
        }
        return deliverEmail(List.of(toEmail.trim()), subject, content, replyTo);
    }

    public DeliveryResult sendProposalAcceptedEmail(
            ContactMessage msg,
            boolean userCreated,
            String temporaryPassword,
            String portalUrl) {
        String subject = "[Proposal Accepted] Welcome to Srikanth's Portal — "
                + (msg.getSubject() != null ? msg.getSubject() : "Collaboration Request");

        String credentialsSection;
        if (userCreated && temporaryPassword != null && !temporaryPassword.isBlank()) {
            credentialsSection = String.format(
                    """
                            A new account has been created for you so you can sign in and chat directly with me:

                            Portal URL:         %s
                            Login Email:        %s
                            Temporary Password: %s

                            Please sign in and keep your credentials secure. You can start an encrypted chat right away from the Chat page!
                            """,
                    portalUrl,
                    msg.getEmail(),
                    temporaryPassword);
        } else {
            credentialsSection = String.format(
                    """
                            Your account (%s) is already active in the application, so you can sign in with your existing credentials at:
                            %s

                            Once signed in, open the Chat section to communicate directly with me in our encrypted chat room.
                            """,
                    msg.getEmail(),
                    portalUrl);
        }

        String body = String.format(
                """
                        Hello %s,

                        Great news! Your inquiry / proposal ("%s") has been accepted.

                        %s
                        Looking forward to collaborating with you!

                        Best regards,
                        Srikanth Yepalagunta
                        """,
                msg.getName(),
                msg.getSubject() != null ? msg.getSubject() : "General Inquiry",
                credentialsSection);

        DeliveryResult userResult = sendDirectEmail(msg.getEmail(), subject, body, fromEmail);

        // Notify admin as well
        String adminBody = String.format(
                "You accepted inquiry #%d from %s (%s).\nAccount auto-created: %s\nUser email delivery: %s (%s)",
                msg.getId(), msg.getName(), msg.getEmail(), userCreated ? "YES" : "NO (already existed)",
                userResult.delivered() ? "DELIVERED" : "NOT DELIVERED", userResult.detail());
        deliverEmail(this.recipients, "[Admin Log] Proposal Accepted — " + msg.getName(), adminBody, msg.getEmail());
        return userResult;
    }

    public DeliveryResult sendProposalRejectedEmail(ContactMessage msg) {
        String subject = "Update regarding your inquiry — "
                + (msg.getSubject() != null ? msg.getSubject() : "Collaboration Request");
        String body = String.format(
                """
                        Hello %s,

                        Thank you very much for reaching out and sharing your proposal ("%s").

                        After careful consideration, I won't be able to move forward with this offer at the moment due to current priorities and availability. I truly appreciate your time and interest, and I wish you all the best with your project.

                        Kind regards,
                        Srikanth Yepalagunta
                        """,
                msg.getName(),
                msg.getSubject() != null ? msg.getSubject() : "General Inquiry");

        DeliveryResult userResult = sendDirectEmail(msg.getEmail(), subject, body, fromEmail);

        String adminBody = String.format(
                "You declined & removed inquiry #%d from %s (%s).\nPolite rejection email delivery: %s (%s)",
                msg.getId(), msg.getName(), msg.getEmail(),
                userResult.delivered() ? "DELIVERED" : "NOT DELIVERED", userResult.detail());
        deliverEmail(this.recipients, "[Admin Log] Inquiry Declined — " + msg.getName(), adminBody, msg.getEmail());
        return userResult;
    }

    public DeliveryResult sendGrievanceReplyEmail(Grievance grievance) {
        if (grievance == null || grievance.getUserEmail() == null || !grievance.getUserEmail().contains("@")) {
            return new DeliveryResult(false, resolvedProvider, "no recipient");
        }
        String subject = String.format("[Grievance %s — CLOSED] Response to: %s",
                grievance.getGrievanceCode(),
                grievance.getSubject());
        String body = String.format(
                """
                        Hello %s,

                        An administrator has responded to your grievance (%s) regarding "%s" (%s).

                        Administrator Response:
                        --------------------------------------------------
                        %s
                        --------------------------------------------------

                        Status: CLOSED
                        Responded At: %s

                        This grievance is now marked as closed. Thank you for bringing this to our attention.

                        Best regards,
                        Srikanth Yepalagunta
                        """,
                grievance.getUserName() != null && !grievance.getUserName().isBlank() ? grievance.getUserName() : "there",
                grievance.getGrievanceCode(),
                grievance.getSubject(),
                grievance.getCategory(),
                grievance.getAdminReply(),
                grievance.getRepliedAt() != null ? grievance.getRepliedAt() : Instant.now());

        return sendDirectEmail(grievance.getUserEmail(), subject, body, fromEmail);
    }

    @Async
    public void sendChatNotificationToBothParties(
            String senderName,
            String senderEmail,
            String senderRole,
            String participantName,
            String participantEmail,
            String messagePreview,
            String portalUrl) {
        String snippet = truncate(messagePreview, 240);
        boolean sentByAdmin = "ADMIN".equalsIgnoreCase(senderRole);

        // 1. Notify the user
        String userSubject = sentByAdmin
                ? "[Go-Seek Chat] New reply from Srikanth (Admin)"
                : "[Go-Seek Chat] Your encrypted message was delivered to Srikanth";
        String userBody = sentByAdmin
                ? String.format(
                        """
                                Hello %s,

                                You have received a new encrypted message from Srikanth (Admin):

                                "%s"

                                Open the Chat section at %s to reply securely.
                                """,
                        participantName != null ? participantName : participantEmail,
                        snippet,
                        portalUrl)
                : String.format(
                        """
                                Hello %s,

                                Your encrypted message has been delivered to Srikanth (Admin):

                                "%s"

                                You will receive a notification as soon as Admin replies. View your conversation at %s.
                                """,
                        participantName != null ? participantName : participantEmail,
                        snippet,
                        portalUrl);
        sendDirectEmail(participantEmail, userSubject, userBody, fromEmail);

        // 2. Notify the admin
        String adminSubject = sentByAdmin
                ? "[Go-Seek Chat] Reply sent to " + (participantName != null ? participantName : participantEmail)
                : "[Go-Seek Chat] New encrypted message from " + (senderName != null ? senderName : senderEmail);
        String adminBody = String.format(
                """
                        Encrypted Chat Activity Notification:

                        From: %s (%s) [%s]
                        Thread Participant: %s (%s)

                        Message:
                        --------------------------------------------------
                        %s
                        --------------------------------------------------

                        Open Admin Console -> Encrypted Chat at %s/admin to respond.
                        """,
                senderName != null ? senderName : senderEmail,
                senderEmail,
                senderRole,
                participantName != null ? participantName : participantEmail,
                participantEmail,
                snippet,
                portalUrl.replaceAll("/+$", ""));
        deliverEmail(this.recipients, adminSubject, adminBody, participantEmail);
    }

    private DeliveryResult deliverEmail(String subject, String content, String replyTo) {
        return deliverEmail(this.recipients, subject, content, replyTo);
    }

    private DeliveryResult deliverEmail(List<String> targetRecipients, String subject, String content, String replyTo) {
        if (targetRecipients == null || targetRecipients.isEmpty()) {
            log.warn("No notification recipient emails configured.");
            return new DeliveryResult(false, resolvedProvider, "no recipients");
        }

        // Delegate to standalone email-service microservice when enabled and configured
        if (isRemoteEmailServiceConfigured()) {
            try {
                EmailServiceClient.RemoteSendEmailResponse remote = emailServiceClient.sendEmail(
                        new EmailServiceClient.RemoteSendEmailRequest(
                                targetRecipients, null, null, subject, content, false, "BACKEND", null));
                if (remote != null && remote.delivered()) {
                    log.info("Email dispatched via email-service ({}) to {}", remote.provider(), targetRecipients);
                    return new DeliveryResult(true, "email-service:" + remote.provider(),
                            remote.detail() != null ? remote.detail() : "sent");
                }
                String remoteErr = remote != null && remote.detail() != null ? remote.detail()
                        : "email-service did not deliver";
                log.warn("email-service did not deliver ({}), falling back to local provider '{}'", remoteErr,
                        resolvedProvider);
                if ("none".equals(resolvedProvider)) {
                    return new DeliveryResult(false, "email-service:" + (remote != null ? remote.provider() : "none"),
                            remoteErr);
                }
            } catch (Exception ex) {
                log.warn("email-service call failed ({}), falling back to local provider '{}'", ex.getMessage(),
                        resolvedProvider);
                if ("none".equals(resolvedProvider)) {
                    return new DeliveryResult(false, "email-service", "email-service unreachable: " + ex.getMessage());
                }
            }
        }

        log.info("Preparing to send email via {} to {}: {}", resolvedProvider, targetRecipients, subject);

        if ("none".equals(resolvedProvider)) {
            log.warn(
                    "Email notifications are not configured. Set RESEND_API_KEY or BREVO_API_KEY (Render free tier blocks SMTP). Logging notification payload locally instead:");
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, "none", "not configured");
        }

        try {
            switch (resolvedProvider) {
                case "resend" -> sendViaResend(targetRecipients, subject, content, replyTo);
                case "brevo" -> sendViaBrevo(targetRecipients, subject, content, replyTo);
                case "smtp" -> sendViaSmtp(targetRecipients, subject, content, replyTo);
                default -> throw new IllegalStateException("Unsupported provider: " + resolvedProvider);
            }
            log.info("Email dispatched via {} to {}", resolvedProvider, targetRecipients);
            return new DeliveryResult(true, resolvedProvider, "sent");
        } catch (RestClientResponseException ex) {
            String responseBody = truncate(ex.getResponseBodyAsString(), 500);
            log.error("Failed to send email via {} (HTTP {}): {}", resolvedProvider, ex.getStatusCode().value(),
                    responseBody);
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, resolvedProvider, "HTTP " + ex.getStatusCode().value());
        } catch (Exception ex) {
            log.error("Failed to send email via {} ({}), logging content locally:", resolvedProvider, ex.getMessage());
            log.info("Email Payload:\nSubject: {}\n{}", subject, content);
            return new DeliveryResult(false, resolvedProvider,
                    ex.getMessage() != null ? ex.getMessage() : "delivery failed");
        }
    }

    private void sendViaResend(List<String> targetRecipients, String subject, String content, String replyTo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", fromName + " <" + resendFrom + ">");
        payload.put("to", targetRecipients);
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

    private void sendViaBrevo(List<String> targetRecipients, String subject, String content, String replyTo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sender", Map.of("name", fromName, "email", fromEmail));
        payload.put("to", targetRecipients.stream().map(email -> Map.of("email", email)).toList());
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

    private void sendViaSmtp(List<String> targetRecipients, String subject, String content, String replyTo) {
        SimpleMailMessage mailMessage = new SimpleMailMessage();
        mailMessage.setTo(targetRecipients.toArray(String[]::new));
        mailMessage.setFrom(fromEmail);
        if (isValidReplyTo(replyTo)) {
            mailMessage.setReplyTo(replyTo.trim());
        }
        mailMessage.setSubject(subject);
        mailMessage.setText(content);
        mailSender.send(mailMessage);
    }

    private static boolean isValidReplyTo(String replyTo) {
        if (replyTo == null)
            return false;
        String trimmed = replyTo.trim();
        return !trimmed.isBlank() && trimmed.contains("@") && !trimmed.chars().anyMatch(Character::isWhitespace);
    }

    private static String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen)
            return text == null ? "" : text;
        return text.substring(0, maxLen) + "...";
    }
}
