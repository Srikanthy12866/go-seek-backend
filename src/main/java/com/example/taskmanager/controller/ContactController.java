package com.example.taskmanager.controller;

import com.example.taskmanager.dto.ContactRequest;
import com.example.taskmanager.dto.ContactResponse;
import com.example.taskmanager.entity.ContactMessage;
import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.service.ContactService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import static com.example.taskmanager.security.AuthGuard.hasAuthority;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/contact")
public class ContactController {
    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContactResponse submitContact(@Valid @RequestBody ContactRequest request) {
        return contactService.submitContact(request);
    }

    @GetMapping
    public List<ContactMessage> listMessages() {
        hasAuthority(AppAuth.CONTACTS_ADMIN);
        return contactService.getAllMessages();
    }

    @PostMapping("/{id}/accept")
    public Map<String, Object> acceptInquiry(@PathVariable Long id, Authentication authentication) {
        hasAuthority(AppAuth.CONTACTS_ADMIN);
        String adminEmail = authentication != null ? authentication.getName() : "admin";
        return contactService.acceptInquiry(id, adminEmail);
    }

    @PostMapping("/{id}/reject")
    public Map<String, Object> rejectInquiry(@PathVariable Long id, Authentication authentication) {
        hasAuthority(AppAuth.CONTACTS_ADMIN);
        String adminEmail = authentication != null ? authentication.getName() : "admin";
        return contactService.rejectAndRemoveInquiry(id, adminEmail);
    }
}
