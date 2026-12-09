package com.example.taskmanager.security;

import java.time.Instant;

public record JwtUserDetails(
        String name,
        Long userId,
        Instant createdAt
) {}
