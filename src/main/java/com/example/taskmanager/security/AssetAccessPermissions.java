package com.example.taskmanager.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Per-API assetAccess permission constants enforced across all go-seek-backend
 * endpoints.
 */
public final class AssetAccessPermissions {
    public static final String ADMIN_DASHBOARD = AppAuth.ADMIN_DASHBOARD.authority();
    public static final String ADMIN_NOTIFICATIONS = AppAuth.ADMIN_NOTIFICATIONS.authority();
    public static final String ADMIN_USERS = AppAuth.ADMIN_USERS.authority();
    public static final String TICKETS_ADMIN = AppAuth.TICKETS_ADMIN.authority();
    public static final String CONTACTS_ADMIN = AppAuth.CONTACTS_ADMIN.authority();
    public static final String CHAT_ADMIN = AppAuth.CHAT_ADMIN.authority();
    public static final String RESUME_ADMIN = AppAuth.RESUME_ADMIN.authority();

    public static final String TICKETS_CLIENT = AppAuth.TICKETS_CLIENT.authority();
    public static final String CHAT_CLIENT = AppAuth.CHAT_CLIENT.authority();
    public static final String TASKS_CLIENT = AppAuth.TASKS_CLIENT.authority();

    public static final List<String> ADMIN_ASSETS = List.of(
            ADMIN_DASHBOARD,
            ADMIN_NOTIFICATIONS,
            ADMIN_USERS,
            TICKETS_ADMIN,
            CONTACTS_ADMIN,
            CHAT_ADMIN,
            RESUME_ADMIN);

    public static final List<String> CLIENT_ASSETS = List.of(
            TICKETS_CLIENT,
            CHAT_CLIENT,
            TASKS_CLIENT);

    public static final List<String> ALL_ASSETS = List.of(
            ADMIN_DASHBOARD,
            ADMIN_NOTIFICATIONS,
            ADMIN_USERS,
            TICKETS_ADMIN,
            CONTACTS_ADMIN,
            CHAT_ADMIN,
            RESUME_ADMIN,
            TICKETS_CLIENT,
            CHAT_CLIENT,
            TASKS_CLIENT);

    private AssetAccessPermissions() {
    }

    /**
     * Backward-compatible fallback for tokens without an explicit assetAccess
     * claim.
     */
    public static Set<String> defaultForRoles(Collection<String> roles, boolean isAdmin) {
        Set<String> assets = new LinkedHashSet<>();
        if (isAdmin || (roles != null && roles.contains("ADMIN"))) {
            assets.addAll(ADMIN_ASSETS);
            // Default admins also have client permissions unless explicitly restricted via
            // JWT assetAccess
            assets.addAll(CLIENT_ASSETS);
        }
        if (roles == null || roles.isEmpty() || roles.contains("CLIENT") || roles.contains("USER")) {
            assets.addAll(CLIENT_ASSETS);
        }
        return assets;
    }
}
