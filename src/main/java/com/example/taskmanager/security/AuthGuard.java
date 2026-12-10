package com.example.taskmanager.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Imperative authority guard using the type-safe {@link AppAuth} enum.
 * Usage: {@code hasAuthority(AppAuth.TICKETS_ADMIN, AppAuth.TICKETS_CLIENT);}
 */
public final class AuthGuard {
    private AuthGuard() {}

    /**
     * Enforces that the current authenticated principal holds AT LEAST ONE of the given authorities.
     */
    public static void hasAuthority(AppAuth... allowed) {
        Set<String> granted = requireAuthenticatedAuthorities();
        if (allowed == null || allowed.length == 0) {
            return;
        }
        boolean matched = Arrays.stream(allowed)
                .map(AppAuth::authority)
                .anyMatch(granted::contains);
        if (!matched) {
            throw new AccessDeniedException("Access denied. Missing required authority.");
        }
    }

    /**
     * Enforces that the current authenticated principal holds ALL of the given authorities.
     */
    public static void hasAllAuthorities(AppAuth... required) {
        Set<String> granted = requireAuthenticatedAuthorities();
        if (required == null || required.length == 0) {
            return;
        }
        boolean allMatched = Arrays.stream(required)
                .map(AppAuth::authority)
                .allMatch(granted::contains);
        if (!allMatched) {
            throw new AccessDeniedException("Access denied. Missing required authorities.");
        }
    }

    private static Set<String> requireAuthenticatedAuthorities() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
