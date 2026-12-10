package com.example.taskmanager.config;

import com.example.taskmanager.security.AppAuth;
import com.example.taskmanager.security.JwtAuthenticationFilter;
import com.example.taskmanager.security.RateLimitingFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtFilter,
            RateLimitingFilter rateLimitingFilter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'"))
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Authentication required or session expired. Please sign in.\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write("{\"status\":403,\"error\":\"Forbidden\",\"message\":\"Access denied. Insufficient permissions.\"}");
                        })
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(
                                "/api/health",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/error",
                                "/api/resume/download",
                                "/api/resume/info"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/contact").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/tickets").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/grievances").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/grievances/my").authenticated()
                        .requestMatchers("/api/grievances/admin/**").hasAuthority(AppAuth.ADMIN.authority())
                        .requestMatchers("/api/internal/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/tickets/track/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/tickets/highlighted").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/tickets/my").hasAuthority(AppAuth.TICKETS_CLIENT.authority())
                        .requestMatchers("/api/tickets/admin/**").hasAuthority(AppAuth.TICKETS_ADMIN.authority())
                        .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/status").hasAuthority(AppAuth.TICKETS_ADMIN.authority())
                        .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/highlight").hasAuthority(AppAuth.TICKETS_ADMIN.authority())
                        .requestMatchers("/api/tickets/**").hasAnyAuthority(
                                AppAuth.TICKETS_ADMIN.authority(),
                                AppAuth.TICKETS_CLIENT.authority())
                        .requestMatchers(HttpMethod.GET, "/api/admin/dashboard").hasAuthority(AppAuth.ADMIN_DASHBOARD.authority())
                        .requestMatchers(HttpMethod.POST, "/api/admin/notifications/test").hasAuthority(AppAuth.ADMIN_NOTIFICATIONS.authority())
                        .requestMatchers("/api/admin/**").hasAuthority(AppAuth.ADMIN.authority())
                        .requestMatchers("/api/contact", "/api/contact/**").hasAuthority(AppAuth.CONTACTS_ADMIN.authority())
                        .requestMatchers("/api/chat/admin/**").hasAuthority(AppAuth.CHAT_ADMIN.authority())
                        .requestMatchers("/api/chat/my", "/api/chat/my/**").hasAuthority(AppAuth.CHAT_CLIENT.authority())
                        .requestMatchers("/api/chat/**").hasAnyAuthority(
                                AppAuth.CHAT_ADMIN.authority(),
                                AppAuth.CHAT_CLIENT.authority())
                        .requestMatchers(HttpMethod.POST, "/api/resume/upload").hasAuthority(AppAuth.RESUME_ADMIN.authority())
                        .requestMatchers("/api/tasks/**").hasAuthority(AppAuth.TASKS_CLIENT.authority())
                        .anyRequest().authenticated())
                .addFilterBefore(rateLimitingFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:3000,http://localhost:5173,https://srikanthy12866.github.io}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        Set<String> originPatterns = new LinkedHashSet<>();
        Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank() && !s.equals("*"))
                .forEach(originPatterns::add);

        // Allow local dev servers and packaged Electron file:// origin ("null") without global "*"
        originPatterns.add("http://localhost:*");
        originPatterns.add("http://127.0.0.1:*");
        originPatterns.add("https://srikanthy12866.github.io");
        originPatterns.add("null");

        configuration.setAllowedOriginPatterns(new ArrayList<>(originPatterns));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Requested-With", "X-Internal-Service-Key", "X-Webhook-Signature"));
        configuration.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
