package com.example.taskmanager.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final Set<String> adminEmails;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            @Value("${app.security.admin-emails:srikanthy12866@gmail.com,sonicc12866@gmail.com}") String adminEmailsCsv) {
        this.jwtService = jwtService;
        this.adminEmails = Arrays.stream(adminEmailsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(String::toLowerCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            if (!token.isBlank()) {
                try {
                    Claims claims = jwtService.validateAndExtractClaims(token);
                    String email = claims.getSubject();
                    String role = jwtService.extractRole(claims);
                    String name = jwtService.extractName(claims);
                    Long userId = jwtService.extractUserId(claims);
                    java.time.Instant createdAt = jwtService.extractCreatedAt(claims);

                    if (email != null && !email.isBlank() && SecurityContextHolder.getContext().getAuthentication() == null) {
                        String normalizedEmail = email.trim().toLowerCase();
                        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
                        if ("ADMIN".equalsIgnoreCase(role) || adminEmails.contains(normalizedEmail)) {
                            authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
                        }

                        var authentication = new UsernamePasswordAuthenticationToken(normalizedEmail, null, authorities);
                        authentication.setDetails(new JwtUserDetails(name, userId, createdAt));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }
                } catch (JwtException | IllegalArgumentException ex) {
                    SecurityContextHolder.clearContext();
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
