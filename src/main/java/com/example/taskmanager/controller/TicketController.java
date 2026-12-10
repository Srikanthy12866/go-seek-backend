package com.example.taskmanager.controller;

import com.example.taskmanager.dto.TicketRequest;
import com.example.taskmanager.dto.TicketResponse;
import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.service.TicketService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static com.example.taskmanager.security.AuthGuard.hasAuthority;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {
    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResponse submitTicket(
            @Valid @RequestBody TicketRequest request,
            Authentication authentication) {
        String authenticatedEmail = authentication != null ? authentication.getName() : null;
        String authenticatedName = null;
        if (authentication != null) {
            if (authentication.getDetails() instanceof com.example.taskmanager.security.JwtUserDetails details) {
                authenticatedName = details.name();
            } else if (authentication.getDetails() instanceof String details) {
                authenticatedName = details;
            }
        }
        return ticketService.createTicket(request, authenticatedEmail, authenticatedName);
    }

    /**
     * Authenticated listing:
     * - ADMIN receives all tickets across all users (with optional source/status/email filters).
     * - USER receives only their own tickets.
     */
    @GetMapping
    public List<TicketResponse> listTickets(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String email,
            Authentication authentication) {
        hasAuthority(AppAuth.TICKETS_ADMIN, AppAuth.TICKETS_CLIENT);
        String callerEmail = requireAuthenticatedEmail(authentication);
        boolean isAdmin = hasAdminRole(authentication);
        if (isAdmin) {
            return ticketService.getAllTicketsForAdmin(source, status, email);
        }
        return ticketService.getOwnTickets(callerEmail, source, status);
    }

    /**
     * Strictly authenticated endpoint returning ONLY tickets raised by the currently signed-in user.
     */
    @GetMapping("/my")
    public List<TicketResponse> getMyTickets(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            Authentication authentication) {
        hasAuthority(AppAuth.TICKETS_CLIENT);
        String callerEmail = requireAuthenticatedEmail(authentication);
        return ticketService.getOwnTickets(callerEmail, source, status);
    }

    /**
     * Strictly ADMIN-only endpoint returning all tickets raised across all users & apps.
     */
    @GetMapping("/admin/all")
    public List<TicketResponse> getAllTicketsAdmin(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String email) {
        hasAuthority(AppAuth.TICKETS_ADMIN);
        return ticketService.getAllTicketsForAdmin(source, status, email);
    }

    /**
     * Publicly visible Top Issues / Top Noted tickets highlighted by Administrators.
     */
    @GetMapping("/highlighted")
    public List<TicketResponse> getHighlightedTickets(
            @RequestParam(required = false) String source) {
        return ticketService.getHighlightedTickets(source);
    }

    /**
     * Public single-ticket status tracker by reference code (sanitized, no raw PII/telemetry).
     */
    @GetMapping("/track/{code}")
    public TicketResponse trackTicket(@PathVariable String code) {
        return ticketService.getByCodePublic(code);
    }

    @GetMapping("/{code}")
    public TicketResponse getTicket(
            @PathVariable String code,
            Authentication authentication) {
        hasAuthority(AppAuth.TICKETS_ADMIN, AppAuth.TICKETS_CLIENT);
        String callerEmail = requireAuthenticatedEmail(authentication);
        boolean isAdmin = hasAdminRole(authentication);
        return ticketService.getByCode(code, callerEmail, isAdmin);
    }

    @PatchMapping("/{id}/status")
    public TicketResponse updateStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        hasAuthority(AppAuth.TICKETS_ADMIN);
        String status = body.getOrDefault("status", "OPEN");
        String resolvedVersion = body.containsKey("resolvedVersion") ? body.get("resolvedVersion") : null;
        String callerEmail = requireAuthenticatedEmail(authentication);
        boolean isAdmin = hasAdminRole(authentication);
        return ticketService.updateStatus(id, status, resolvedVersion, callerEmail, isAdmin);
    }

    @PatchMapping("/{id}/highlight")
    public TicketResponse updateHighlight(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        hasAuthority(AppAuth.TICKETS_ADMIN);
        Object rawHighlighted = body.get("highlighted");
        boolean highlighted = rawHighlighted instanceof Boolean b
                ? b
                : rawHighlighted != null && Boolean.parseBoolean(String.valueOf(rawHighlighted));
        String label = body.get("highlightLabel") != null ? String.valueOf(body.get("highlightLabel")) : "TOP_ISSUE";
        String resolvedVersion = body.containsKey("resolvedVersion") && body.get("resolvedVersion") != null
                ? String.valueOf(body.get("resolvedVersion"))
                : null;
        String callerEmail = requireAuthenticatedEmail(authentication);
        boolean isAdmin = hasAdminRole(authentication);
        return ticketService.updateHighlight(id, highlighted, label, resolvedVersion, callerEmail, isAdmin);
    }

    private String requireAuthenticatedEmail(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return authentication.getName();
    }

    private boolean hasAdminRole(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
