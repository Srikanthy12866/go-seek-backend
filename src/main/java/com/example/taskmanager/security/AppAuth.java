package com.example.taskmanager.security;

/**
 * Type-safe enum of roles and per-API assetAccess authorities across go-seek-backend.
 */
public enum AppAuth {
    // Role authorities
    ADMIN("ROLE_ADMIN"),
    CLIENT("ROLE_CLIENT"),
    USER("ROLE_USER"),

    // Per-API Admin assetAccess authorities
    ADMIN_DASHBOARD("asset:admin:dashboard"),
    ADMIN_NOTIFICATIONS("asset:admin:notifications"),
    ADMIN_USERS("asset:admin:users"),
    TICKETS_ADMIN("asset:tickets:admin"),
    CONTACTS_ADMIN("asset:contacts:admin"),
    CHAT_ADMIN("asset:chat:admin"),
    RESUME_ADMIN("asset:resume:admin"),

    // Per-API Client assetAccess authorities
    TICKETS_CLIENT("asset:tickets:client"),
    CHAT_CLIENT("asset:chat:client"),
    TASKS_CLIENT("asset:tasks:client");

    private final String authority;

    AppAuth(String authority) {
        this.authority = authority;
    }

    public String authority() {
        return authority;
    }
}
