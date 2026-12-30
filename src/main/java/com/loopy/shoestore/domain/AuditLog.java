package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record AuditLog(
        long id,
        Long actorId,
        String actorUsername,
        String action,
        String entityType,
        String entityId,
        String oldValueJson,
        String newValueJson,
        LocalDateTime createdAt
) {
}
