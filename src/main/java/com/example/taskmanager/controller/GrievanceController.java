package com.example.taskmanager.controller;

import com.example.taskmanager.entity.Grievance;
import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.security.JwtUserDetails;
import com.example.taskmanager.service.GrievanceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static com.example.taskmanager.security.AuthGuard.hasAuthority;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/grievances")
public class GrievanceController {

    private final GrievanceService grievanceService;

    public GrievanceController(GrievanceService grievanceService) {
        this.grievanceService = grievanceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Grievance fileGrievance(
            @RequestBody Map<String, String> body,
            Authentication authentication,
            HttpServletRequest request) {
        String email = body.get("email");
        String name = body.get("name");
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getName() != null
                && !"anonymousUser".equals(authentication.getName())) {
            email = authentication.getName();
            if ((name == null || name.isBlank()) && authentication.getDetails() instanceof JwtUserDetails details) {
                name = details.name();
            }
        }
        String ipDetails = body.get("ipDetails");
        if (ipDetails == null || ipDetails.isBlank()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            String remoteIp = (forwarded != null && !forwarded.isBlank())
                    ? forwarded.split(",")[0].trim()
                    : request.getRemoteAddr();
            if (remoteIp != null && !remoteIp.isBlank()) {
                ipDetails = "IP: " + remoteIp;
            }
        }
        return grievanceService.createGrievance(
                name,
                email,
                body.get("category"),
                body.get("subject"),
                body.get("description"),
                body.get("locationInfo"),
                ipDetails,
                body.get("systemDetails")
        );
    }

    @GetMapping("/my")
    public List<Grievance> getMyGrievances(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || "anonymousUser".equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        return grievanceService.getMyGrievances(authentication.getName());
    }

    @GetMapping("/admin/all")
    public List<Grievance> getAllGrievances() {
        hasAuthority(AppAuth.ADMIN);
        return grievanceService.getAllGrievancesForAdmin();
    }

    @PostMapping("/admin/{id}/reply")
    public Map<String, Object> replyToGrievance(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        hasAuthority(AppAuth.ADMIN);
        String adminEmail = authentication != null ? authentication.getName() : "admin";
        return grievanceService.replyAndCloseGrievance(id, body.get("reply"), adminEmail);
    }
}
