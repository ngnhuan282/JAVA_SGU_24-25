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
        LocalDateTime updatedAt
) {
    public boolean isLockedAt(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }
}
