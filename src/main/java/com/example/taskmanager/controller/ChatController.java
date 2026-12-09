package com.example.taskmanager.controller;

import com.example.taskmanager.security.JwtUserDetails;
import com.example.taskmanager.service.ChatService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/my")
    public Map<String, Object> getMyChat(Authentication authentication) {
        String email = requireEmail(authentication);
        JwtUserDetails details = extractDetails(authentication);
        return chatService.getMyThreadAndMessages(email, details.name(), details.userId(), details.createdAt());
    }

    @PostMapping("/my/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> sendMyMessage(
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        String email = requireEmail(authentication);
        JwtUserDetails details = extractDetails(authentication);
        return chatService.sendMessageAsUser(
                email,
                details.name(),
                details.userId(),
                details.createdAt(),
                body.get("content")
        );
    }

    @GetMapping("/notifications/unread")
    public Map<String, Object> getUnreadNotifications(Authentication authentication) {
        String email = requireEmail(authentication);
        return chatService.getUnreadSummary(email, isAdmin(authentication));
    }

    @GetMapping("/admin/threads")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Map<String, Object>> listAllThreads() {
        return chatService.listAllThreadsForAdmin();
    }

    @PostMapping("/admin/threads/start")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> startThread(@RequestBody Map<String, String> body) {
        return chatService.startThreadAsAdmin(body.get("email"), body.get("name"));
    }

    @GetMapping("/admin/threads/{threadId}/messages")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> getThreadMessages(@PathVariable Long threadId) {
        return chatService.getThreadMessagesForAdmin(threadId);
    }

    @PostMapping("/admin/threads/{threadId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> replyAsAdmin(
            @PathVariable Long threadId,
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        String adminEmail = requireEmail(authentication);
        JwtUserDetails details = extractDetails(authentication);
        return chatService.sendMessageAsAdmin(threadId, adminEmail, details.name(), body.get("content"));
    }

    private String requireEmail(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return authentication.getName();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private JwtUserDetails extractDetails(Authentication authentication) {
        if (authentication != null && authentication.getDetails() instanceof JwtUserDetails details) {
            return details;
        }
        String fallbackName = (authentication != null && authentication.getDetails() instanceof String s) ? s : null;
        return new JwtUserDetails(fallbackName, null, (Instant) null);
    }
}
