package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

/**
 * Dynamic Permission Group (Nhóm quyền) that can be freely created, edited, deleted,
 * and assigned to any staff account.
 */
public record PermissionGroup(
        long id,
        String code,
        String name,
        String description,
        boolean systemGroup,
        boolean active,
        int assignedAccountCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    @Override
    public String toString() {
        return name;
    }
}
