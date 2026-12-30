package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Account(
        long id,
        long employeeId,
        String employeeCode,
        String employeeFullName,
        boolean employeeActive,
        String username,
        String passwordHash,
        Role role,
        int failedAttempts,
        LocalDateTime lockedUntil,
        boolean active,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long permissionGroupId,
        String permissionGroupName
) {
    /**
     * Backwards-compatible constructor without explicit permissionGroupId/Name.
     */
    public Account(
            long id, long employeeId, String employeeCode, String employeeFullName, boolean employeeActive,
            String username, String passwordHash, Role role, int failedAttempts, LocalDateTime lockedUntil,
            boolean active, LocalDateTime lastLoginAt, LocalDateTime createdAt, LocalDateTime updatedAt
    ) {
        this(id, employeeId, employeeCode, employeeFullName, employeeActive, username, passwordHash,
                role, failedAttempts, lockedUntil, active, lastLoginAt, createdAt, updatedAt,
                null, role != null ? role.getDisplayName() : null);
    }

    public boolean isLockedAt(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public String effectiveGroupDisplayName() {
        return (permissionGroupName != null && !permissionGroupName.isBlank())
                ? permissionGroupName
                : (role != null ? role.getDisplayName() : "—");
    }
}
