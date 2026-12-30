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
        Role role,
        Long permissionGroupId,
        String permissionGroupName
) {
    /**
     * Backwards-compatible constructor without explicit permissionGroupId/Name.
     */
    public AuthenticatedUser(long accountId, long employeeId, String employeeCode,
                             String username, String fullName, Role role) {
        this(accountId, employeeId, employeeCode, username, fullName, role,
                null, role != null ? role.getDisplayName() : null);
    }

    public String effectiveGroupDisplayName() {
        return (permissionGroupName != null && !permissionGroupName.isBlank())
                ? permissionGroupName
                : (role != null ? role.getDisplayName() : "");
    }
}
