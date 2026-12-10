package com.example.taskmanager.service;

import com.example.taskmanager.dto.TicketCreatedEvent;
import com.example.taskmanager.dto.TicketRequest;
import com.example.taskmanager.dto.TicketResponse;
import com.example.taskmanager.entity.Ticket;
import com.example.taskmanager.repository.TicketRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class TicketService {
    private final TicketRepository ticketRepository;
    private final EmailService emailService;
    private final KafkaEventPublisher kafkaEventPublisher;

    public TicketService(
            TicketRepository ticketRepository,
            EmailService emailService,
            KafkaEventPublisher kafkaEventPublisher) {
        this.ticketRepository = ticketRepository;
        this.emailService = emailService;
        this.kafkaEventPublisher = kafkaEventPublisher;
    }

    @Transactional
    public TicketResponse createTicket(TicketRequest request) {
        return createTicket(request, null, null);
    }

    @Transactional
    public TicketResponse createTicket(TicketRequest request, String authenticatedEmail, String authenticatedName) {
        Ticket ticket = new Ticket();
        ticket.setAppSource(request.appSource().trim());
        ticket.setTitle(request.title().trim());
        ticket.setDescription(request.description().trim());

        // When authenticated, always bind ownership to the verified JWT email to
        // prevent spoofing
        String resolvedEmail = (authenticatedEmail != null && !authenticatedEmail.isBlank())
                ? authenticatedEmail.trim().toLowerCase()
                : request.userEmail().trim().toLowerCase();
        ticket.setUserEmail(resolvedEmail);

        String resolvedName = (request.userName() != null && !request.userName().isBlank())
                ? request.userName().trim()
                : (authenticatedName != null && !authenticatedName.isBlank() ? authenticatedName.trim() : "Anonymous");
        ticket.setUserName(resolvedName);

        String rawPriority = request.priority();
        String priority = (rawPriority != null
                && List.of("LOW", "MEDIUM", "HIGH", "CRITICAL").contains(rawPriority.trim().toUpperCase()))
                        ? rawPriority.trim().toUpperCase()
                        : "MEDIUM";
        ticket.setPriority(priority);
        ticket.setStatus("OPEN");
        ticket.setSystemInfo(request.systemInfo());

        Ticket saved = ticketRepository.save(ticket);

        // 1. Emit Kafka event if enabled (non-blocking)
        try {
            kafkaEventPublisher.publishTicketCreated(new TicketCreatedEvent(
                    saved.getTicketCode(),
                    saved.getAppSource(),
                    saved.getTitle(),
                    saved.getUserEmail(),
                    saved.getPriority(),
                    Instant.now()));
        } catch (Exception ex) {
            // Non-blocking
        }

        // Note: Per notification policy, raising an issue does NOT create user
        // credentials
        // and does NOT send an immediate email. Admin is emailed only if the ticket
        // stays
        // unresolved past 2 days, and the user is emailed when it is RESOLVED or
        // CLOSED.

        return TicketResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getOwnTickets(String userEmail, String source, String status) {
        if (userEmail == null || userEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required to view your tickets");
        }
        List<Ticket> list = ticketRepository.findByUserEmailOrderByCreatedAtDesc(userEmail.trim().toLowerCase());
        return filterTickets(list, source, status, null).stream().map(TicketResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getAllTicketsForAdmin(String source, String status, String emailFilter) {
        List<Ticket> list = (source != null && !source.isBlank())
                ? ticketRepository.findByAppSourceOrderByCreatedAtDesc(source.trim())
                : ticketRepository.findAllByOrderByCreatedAtDesc();
        return filterTickets(list, source, status, emailFilter).stream().map(TicketResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getTicketsForUser(String userEmail, String source, boolean isAdmin) {
        if (isAdmin) {
            return getAllTicketsForAdmin(source, null, null);
        }
        return getOwnTickets(userEmail, source, null);
    }

    private List<Ticket> filterTickets(List<Ticket> list, String source, String status, String emailFilter) {
        var stream = list.stream();
        if (source != null && !source.isBlank()) {
            String src = source.trim().toLowerCase();
            stream = stream.filter(t -> t.getAppSource() != null
                    && (t.getAppSource().equalsIgnoreCase(src)
                            || t.getAppSource().toLowerCase().contains(src)));
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim();
            stream = stream.filter(t -> st.equalsIgnoreCase(t.getStatus()));
        }
        if (emailFilter != null && !emailFilter.isBlank()) {
            String query = emailFilter.trim().toLowerCase();
            stream = stream.filter(t -> (t.getUserEmail() != null && t.getUserEmail().toLowerCase().contains(query))
                    || (t.getTicketCode() != null && t.getTicketCode().toLowerCase().contains(query))
                    || (t.getTitle() != null && t.getTitle().toLowerCase().contains(query)));
        }
        return stream.toList();
    }

    @Transactional(readOnly = true)
    public TicketResponse getByCode(String code, String callerEmail, boolean isAdmin) {
        Ticket ticket = ticketRepository.findByTicketCode(code.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        if (!isAdmin && (callerEmail == null || !callerEmail.equalsIgnoreCase(ticket.getUserEmail()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied: You do not own this ticket");
        }

        return TicketResponse.from(ticket);
    }

    @Transactional(readOnly = true)
    public TicketResponse getByCodePublic(String code) {
        Ticket ticket = ticketRepository.findByTicketCode(code.trim())
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found with code: " + code));
        return TicketResponse.publicView(ticket);
    }

    @Transactional
    public TicketResponse updateStatus(Long id, String status, String callerEmail, boolean isAdmin) {
        return updateStatus(id, status, null, callerEmail, isAdmin);
    }

    @Transactional
    public TicketResponse updateStatus(Long id, String status, String resolvedVersion, String callerEmail,
            boolean isAdmin) {
        if (!isAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Access denied: Only administrators can update ticket status");
        }

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        String normalizedStatus = status != null ? status.trim().toUpperCase() : "OPEN";
        if (!List.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED").contains(normalizedStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid status. Allowed values: OPEN, IN_PROGRESS, RESOLVED, CLOSED");
        }

        String previousStatus = ticket.getStatus();
        ticket.setStatus(normalizedStatus);
        if (resolvedVersion != null) {
            String trimmedVer = resolvedVersion.trim();
            ticket.setResolvedVersion(trimmedVer.isBlank() ? null : trimmedVer);
        }
        Ticket saved = ticketRepository.save(ticket);

        // Rule: Notify ticket reporter when ticket transitions to RESOLVED or CLOSED
        if ((normalizedStatus.equals("RESOLVED") || normalizedStatus.equals("CLOSED"))
                && !normalizedStatus.equalsIgnoreCase(previousStatus)) {
            try {
                emailService.sendTicketResolvedOrClosedNotification(saved);
            } catch (Exception ex) {
                // Non-blocking
            }
        }

        return TicketResponse.from(saved);
    }

    /**
     * Scheduled check (every hour): notify Admin when any OPEN or IN_PROGRESS
     * ticket
     * has crossed 2 days (48 hours) without being resolved or closed.
     */
    @Scheduled(fixedDelayString = "${app.tickets.overdue-check-ms:3600000}", initialDelay = 60000)
    @Transactional
    public void notifyOverdueTickets() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(48));
        List<Ticket> overdue = ticketRepository.findByStatusInAndOverdueNotifiedAtIsNullAndCreatedAtBefore(
                List.of("OPEN", "IN_PROGRESS"),
                cutoff);
        for (Ticket ticket : overdue) {
            ticket.setOverdueNotifiedAt(Instant.now());
            ticketRepository.save(ticket);
            try {
                emailService.sendTicketOverdueAdminNotification(ticket);
            } catch (Exception ex) {
                // Non-blocking
            }
        }
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getHighlightedTickets(String source) {
        List<Ticket> list = ticketRepository.findByHighlightedTrueOrderByHighlightedAtDescCreatedAtDesc();
        return filterTickets(list, source, null, null).stream()
                .map(TicketResponse::publicView)
                .toList();
    }

    @Transactional
    public TicketResponse updateHighlight(
            Long id,
            boolean highlighted,
            String highlightLabel,
            String callerEmail,
            boolean isAdmin) {
        return updateHighlight(id, highlighted, highlightLabel, null, callerEmail, isAdmin);
    }

    @Transactional
    public TicketResponse updateHighlight(
            Long id,
            boolean highlighted,
            String highlightLabel,
            String resolvedVersion,
            String callerEmail,
            boolean isAdmin) {
        if (!isAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Access denied: Only administrators can highlight tickets");
        }

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        if (highlighted) {
            String normalizedLabel = (highlightLabel == null || highlightLabel.isBlank())
                    ? "TOP_ISSUE"
                    : highlightLabel.trim().toUpperCase().replace(" ", "_");
            if (!List.of("TOP_ISSUE", "TOP_NOTED").contains(normalizedLabel)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid highlightLabel. Allowed values: TOP_ISSUE, TOP_NOTED");
            }
            ticket.setHighlighted(true);
            ticket.setHighlightLabel(normalizedLabel);
            ticket.setHighlightedAt(Instant.now());
            ticket.setHighlightedBy(callerEmail != null ? callerEmail.trim().toLowerCase() : "admin");
        } else {
            ticket.setHighlighted(false);
            ticket.setHighlightLabel(null);
            ticket.setHighlightedAt(null);
            ticket.setHighlightedBy(null);
        }

        if (resolvedVersion != null) {
            String trimmedVer = resolvedVersion.trim();
            ticket.setResolvedVersion(trimmedVer.isBlank() ? null : trimmedVer);
        }

        return TicketResponse.from(ticketRepository.save(ticket));
    }
}
