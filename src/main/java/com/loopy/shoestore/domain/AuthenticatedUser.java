package com.loopy.shoestore.domain;

/**
 * Immutable authenticated principal held in SessionContext.
 */
public record AuthenticatedUser(
        long accountId,
        long employeeId,
        String employeeCode,
        String username,
        String fullName,
        Role role
) {
}
