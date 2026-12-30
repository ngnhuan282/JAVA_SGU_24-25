package com.loopy.shoestore.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuditLog;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.repository.AuditLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;

/**
 * Records sensitive business and security actions with JSON before/after snapshots.
 */
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository auditLogRepository;
    private final SessionContext sessionContext;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, SessionContext sessionContext) {
        this.auditLogRepository = auditLogRepository;
        this.sessionContext = sessionContext;
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public void record(String action, String entityType, String entityId, Object oldValue, Object newValue) {
        AuthenticatedUser actor = sessionContext.getCurrentUser().orElse(null);
        Long actorId = actor != null ? actor.accountId() : null;
        String actorUsername = actor != null ? actor.username() : "SYSTEM";
        recordForActor(actorId, actorUsername, action, entityType, entityId, oldValue, newValue);
    }

    public void recordForActor(Long actorId, String actorUsername, String action,
                               String entityType, String entityId, Object oldValue, Object newValue) {
        String oldJson = toJson(oldValue);
        String newJson = toJson(newValue);
        auditLogRepository.create(actorId, actorUsername, action, entityType, entityId, oldJson, newJson);
    }

    public PageResult<AuditLog> searchLogs(String actorUsername, String action, String entityType,
                                           LocalDateTime from, LocalDateTime to, int page, int size) {
        sessionContext.requirePermission(AppModule.AUDIT, PermissionAction.VIEW);
        return auditLogRepository.search(actorUsername, action, entityType, from, to, page, size);
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return s;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize audit payload to JSON: {}", e.getMessage());
            return null;
        }
    }
}
