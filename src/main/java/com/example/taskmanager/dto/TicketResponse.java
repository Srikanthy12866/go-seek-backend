package com.example.taskmanager.dto;

import com.example.taskmanager.entity.Ticket;
import java.time.Instant;

public record TicketResponse(
        Long id,
        String ticketCode,
        String appSource,
        String title,
        String description,
        String userName,
        String userEmail,
        String priority,
        String status,
        String systemInfo,
        boolean highlighted,
        String highlightLabel,
        Instant highlightedAt,
        String resolvedVersion,
        Instant createdAt,
        Instant updatedAt
) {
    public static TicketResponse from(Ticket t) {
        return new TicketResponse(
                t.getId(),
                t.getTicketCode(),
                t.getAppSource(),
                t.getTitle(),
                t.getDescription(),
                t.getUserName(),
                t.getUserEmail(),
                t.getPriority(),
                t.getStatus(),
                t.getSystemInfo(),
                t.isHighlighted(),
                t.getHighlightLabel(),
                t.getHighlightedAt(),
                t.getResolvedVersion(),
                t.getCreatedAt(),
                t.getUpdatedAt()
        );
    }

    /**
     * Redacted view for unauthenticated public ticket code tracking and public highlighted top issues:
     * masks reporter email and omits raw hardware diagnostics.
     */
    public static TicketResponse publicView(Ticket t) {
        return new TicketResponse(
                t.getId(),
                t.getTicketCode(),
                t.getAppSource(),
                t.getTitle(),
                t.getDescription(),
                t.getUserName(),
                maskEmail(t.getUserEmail()),
                t.getPriority(),
                t.getStatus(),
                null,
                t.isHighlighted(),
                t.getHighlightLabel(),
                t.getHighlightedAt(),
                t.getResolvedVersion(),
                t.getCreatedAt(),
                t.getUpdatedAt()
        );
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@", 2);
        String local = parts[0];
        String visible = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return visible + "***@" + parts[1];
    }
}
