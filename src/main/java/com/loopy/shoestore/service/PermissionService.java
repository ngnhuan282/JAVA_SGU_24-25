package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.GroupPermission;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.RolePermission;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.PermissionGroupRepository;
import com.loopy.shoestore.repository.RolePermissionRepository;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Manages fully dynamic Custom Permission Groups (Nhóm quyền) and their
 * Module x CRUD (VIEW / CREATE / UPDATE / DELETE) permission matrices.
 */
public class PermissionService {

    private static final Pattern GROUP_CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{2,50}$");

    private final RolePermissionRepository permissionRepository;
    private final PermissionGroupRepository groupRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;

    public PermissionService(
            RolePermissionRepository permissionRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this(permissionRepository, null, txManager, sessionContext, auditService, eventBus);
    }

    public PermissionService(
            RolePermissionRepository permissionRepository,
            PermissionGroupRepository groupRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this.permissionRepository = permissionRepository;
        this.groupRepository = groupRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
    }

    // =========================================================================
    // Dynamic Custom Permission Group CRUD (v4.0)
    // =========================================================================

    public List<PermissionGroup> listGroups(String keyword, boolean activeOnly) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.VIEW);
        return requireGroupRepository().findAll(keyword, activeOnly);
    }

    /**
     * Used by StaffPanel (account filter & assignment dropdowns).
     */
    public List<PermissionGroup> listGroupsForAssignment(boolean activeOnly) {
        if (!sessionContext.hasPermission(AppModule.STAFF, PermissionAction.VIEW)
                && !sessionContext.hasPermission(AppModule.PERMISSION, PermissionAction.VIEW)) {
            sessionContext.requirePermission(AppModule.STAFF, PermissionAction.VIEW);
        }
        return requireGroupRepository().findAll(null, activeOnly);
    }

    public List<GroupPermission> getPermissionsForGroup(long groupId) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.VIEW);
        PermissionGroup group = requireGroupRepository().findById(groupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + groupId));
        return loadOrderedGroupPermissions(group);
    }

    public PermissionGroup createGroup(
            String code,
            String name,
            String description,
            Long templateGroupId,
            List<GroupPermission> initialItems
    ) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.CREATE);
        PermissionGroupRepository repo = requireGroupRepository();

        String cleanName = validateGroupName(name);
        String cleanDesc = cleanDescription(description);
        String finalCode = (code == null || code.isBlank())
                ? repo.nextGroupCode()
                : code.trim().toUpperCase();
        if (!GROUP_CODE_PATTERN.matcher(finalCode).matches()) {
            throw new ValidationException("Mã nhóm quyền chỉ gồm chữ in hoa, số, '_' hoặc '-' (2–50 ký tự).");
        }

        repo.findByCode(finalCode).ifPresent(existing -> {
            throw new DuplicateResourceException("Mã nhóm quyền '" + finalCode + "' đã tồn tại.");
        });
        repo.findByNameIgnoreCase(cleanName).ifPresent(existing -> {
            throw new DuplicateResourceException("Tên nhóm quyền '" + cleanName + "' đã tồn tại.");
        });

        List<GroupPermission> seedMatrix = buildInitialMatrix(templateGroupId, initialItems);

        PermissionGroup created = txManager.executeInTransaction(() -> {
            long newId = repo.create(finalCode, cleanName, cleanDesc);
            for (GroupPermission gp : seedMatrix) {
                repo.upsertItem(newId, gp.module(), gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete());
            }
            auditService.record(
                    "PERMISSION_GROUP_CREATED",
                    "PERMISSION_GROUP",
                    finalCode,
                    null,
                    Map.of("code", finalCode, "name", cleanName, "permissions", summarizeGroup(seedMatrix))
            );
            return repo.findById(newId).orElseThrow();
        });

        eventBus.publish(new AppEvents.PermissionsChangedEvent(null, created.id()));
        return created;
    }

    public PermissionGroup updateGroupInfo(long groupId, String name, String description, boolean active) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.UPDATE);
        PermissionGroupRepository repo = requireGroupRepository();

        PermissionGroup existing = repo.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + groupId));
        String cleanName = validateGroupName(name);
        String cleanDesc = cleanDescription(description);

        if (existing.systemGroup() && !active) {
            throw new BusinessException("Không thể vô hiệu hóa nhóm quyền hệ thống '" + existing.name() + "'.");
        }
        if (!active && repo.countAssignedAccounts(groupId) > 0) {
            throw new BusinessException(
                    "Nhóm quyền '" + existing.name() + "' đang được gán cho "
                            + existing.assignedAccountCount()
                            + " tài khoản. Vui lòng chuyển nhóm cho các tài khoản trước khi vô hiệu hóa."
            );
        }

        repo.findByNameIgnoreCase(cleanName)
                .filter(other -> other.id() != groupId)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Tên nhóm quyền '" + cleanName + "' đã được sử dụng.");
                });

        PermissionGroup updated = txManager.executeInTransaction(() -> {
            repo.update(groupId, cleanName, cleanDesc, active);
            auditService.record(
                    "PERMISSION_GROUP_UPDATED",
                    "PERMISSION_GROUP",
                    existing.code(),
                    Map.of("name", existing.name(), "description", existing.description() != null ? existing.description() : "", "active", existing.active()),
                    Map.of("name", cleanName, "description", cleanDesc != null ? cleanDesc : "", "active", active)
            );
            return repo.findById(groupId).orElseThrow();
        });

        eventBus.publish(new AppEvents.PermissionsChangedEvent(resolveSystemRole(updated.code()), updated.id()));
        return updated;
    }

    public List<GroupPermission> updateGroupPermissions(long groupId, List<GroupPermission> updates) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.UPDATE);
        PermissionGroupRepository repo = requireGroupRepository();

        PermissionGroup group = repo.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + groupId));
        if (updates == null || updates.isEmpty()) {
            throw new ValidationException("Danh sách phân quyền không được để trống.");
        }

        Role systemRole = resolveSystemRole(group.code());
        boolean isOwnGroup = (actor.permissionGroupId() != null && actor.permissionGroupId().equals(groupId))
                || (actor.permissionGroupId() == null && systemRole != null && systemRole == actor.role());

        List<GroupPermission> before = loadOrderedGroupPermissions(group);
        List<GroupPermission> sanitized = new ArrayList<>();
        for (GroupPermission row : updates) {
            boolean canCreate = row.canCreate();
            boolean canUpdate = row.canUpdate();
            boolean canDelete = row.canDelete();
            // Any write action implies VIEW access
            boolean canView = row.canView() || canCreate || canUpdate || canDelete;

            // Self-lockout safety guard for ADMIN group and the administrator's own group
            if ((systemRole == Role.ADMIN || isOwnGroup) && row.module() == AppModule.PERMISSION) {
                canView = true;
                canUpdate = true;
            }
            sanitized.add(new GroupPermission(row.id(), groupId, row.module(), canView, canCreate, canUpdate, canDelete));
        }

        List<GroupPermission> after = txManager.executeInTransaction(() -> {
            for (GroupPermission gp : sanitized) {
                repo.upsertItem(groupId, gp.module(), gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete());
                if (systemRole != null && permissionRepository != null) {
                    permissionRepository.upsert(systemRole, gp.module(), gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete());
                }
            }
            auditService.record(
                    "PERMISSION_GROUP_MATRIX_UPDATED",
                    "PERMISSION_GROUP",
                    group.code(),
                    summarizeGroup(before),
                    summarizeGroup(sanitized)
            );
            return loadOrderedGroupPermissions(group);
        });

        if (isOwnGroup) {
            sessionContext.setPermissions(toGroupPermissionMap(after));
        }
        eventBus.publish(new AppEvents.PermissionsChangedEvent(systemRole, groupId));
        return after;
    }

    public void deleteGroup(long groupId) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.DELETE);
        PermissionGroupRepository repo = requireGroupRepository();

        PermissionGroup existing = repo.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + groupId));
        if (existing.systemGroup()) {
            throw new BusinessException("Không thể xóa nhóm quyền hệ thống mặc định '" + existing.name() + "'.");
        }
        long assigned = repo.countAssignedAccounts(groupId);
        if (assigned > 0) {
            throw new BusinessException(
                    "Không thể xóa nhóm quyền '" + existing.name() + "' vì đang có " + assigned
                            + " tài khoản thuộc nhóm này. Vui lòng chuyển nhóm cho các tài khoản trước khi xóa."
            );
        }

        txManager.executeInTransactionWithoutResult(() -> {
            repo.deleteById(groupId);
            auditService.record(
                    "PERMISSION_GROUP_DELETED",
                    "PERMISSION_GROUP",
                    existing.code(),
                    Map.of("code", existing.code(), "name", existing.name()),
                    null
            );
        });

        eventBus.publish(new AppEvents.PermissionsChangedEvent(null, groupId));
    }

    public List<GroupPermission> resetSystemGroupToDefaults(long groupId) {
        PermissionGroup group = requireGroupRepository().findById(groupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + groupId));
        Role sysRole = resolveSystemRole(group.code());
        if (sysRole == null) {
            throw new BusinessException("Chỉ nhóm quyền hệ thống mới có bộ quyền mặc định để khôi phục.");
        }
        List<GroupPermission> defaults = new ArrayList<>();
        for (AppModule module : AppModule.values()) {
            RolePermission rp = AppModule.defaultPermission(sysRole, module);
            defaults.add(new GroupPermission(0L, groupId, module, rp.canView(), rp.canCreate(), rp.canUpdate(), rp.canDelete()));
        }
        return updateGroupPermissions(groupId, defaults);
    }

    // =========================================================================
    // Role-level API (v3 compatibility, kept seamlessly synced with system groups)
    // =========================================================================

    public List<RolePermission> getPermissionsForRole(Role role) {
        sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.VIEW);
        return loadOrderedRolePermissions(role);
    }

    public Map<AppModule, EnumSet<PermissionAction>> loadPermissionMap(Role role) {
        return toPermissionMap(loadOrderedRolePermissions(role));
    }

    public List<RolePermission> updateRolePermissions(Role role, List<RolePermission> updates) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.PERMISSION, PermissionAction.UPDATE);
        if (role == null) {
            throw new ValidationException("Vui lòng chọn vai trò cần phân quyền.");
        }
        if (updates == null || updates.isEmpty()) {
            throw new ValidationException("Danh sách phân quyền không được để trống.");
        }

        List<RolePermission> before = loadOrderedRolePermissions(role);
        List<RolePermission> sanitized = new ArrayList<>();
        for (RolePermission row : updates) {
            boolean canCreate = row.canCreate();
            boolean canUpdate = row.canUpdate();
            boolean canDelete = row.canDelete();
            boolean canView = row.canView() || canCreate || canUpdate || canDelete;

            if (role == Role.ADMIN && row.module() == AppModule.PERMISSION) {
                canView = true;
                canUpdate = true;
            }
            sanitized.add(new RolePermission(row.id(), role, row.module(), canView, canCreate, canUpdate, canDelete));
        }

        Long systemGroupId = (groupRepository != null)
                ? groupRepository.findByCode(role.name()).map(PermissionGroup::id).orElse(null)
                : null;

        List<RolePermission> after = txManager.executeInTransaction(() -> {
            for (RolePermission rp : sanitized) {
                permissionRepository.upsert(role, rp.module(), rp.canView(), rp.canCreate(), rp.canUpdate(), rp.canDelete());
                if (groupRepository != null && systemGroupId != null) {
                    groupRepository.upsertItem(systemGroupId, rp.module(), rp.canView(), rp.canCreate(), rp.canUpdate(), rp.canDelete());
                }
            }
            auditService.record(
                    "ROLE_PERMISSIONS_UPDATED",
                    "ROLE_PERMISSION",
                    role.name(),
                    summarizeRole(before),
                    summarizeRole(sanitized)
            );
            return loadOrderedRolePermissions(role);
        });

        boolean affectsActor = (systemGroupId != null && systemGroupId.equals(actor.permissionGroupId()))
                || (actor.permissionGroupId() == null && actor.role() == role);
        if (affectsActor) {
            sessionContext.setPermissions(toPermissionMap(after));
        }
        eventBus.publish(new AppEvents.PermissionsChangedEvent(role, systemGroupId));
        return after;
    }

    public List<RolePermission> resetRoleToDefaults(Role role) {
        List<RolePermission> defaults = new ArrayList<>();
        for (AppModule module : AppModule.values()) {
            defaults.add(AppModule.defaultPermission(role, module));
        }
        return updateRolePermissions(role, defaults);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private List<GroupPermission> buildInitialMatrix(Long templateGroupId, List<GroupPermission> initialItems) {
        Map<AppModule, GroupPermission> byModule = new EnumMap<>(AppModule.class);
        if (initialItems != null && !initialItems.isEmpty()) {
            for (GroupPermission gp : initialItems) {
                boolean canView = gp.canView() || gp.canCreate() || gp.canUpdate() || gp.canDelete();
                byModule.put(gp.module(), new GroupPermission(0L, 0L, gp.module(), canView, gp.canCreate(), gp.canUpdate(), gp.canDelete()));
            }
        } else if (templateGroupId != null) {
            Optional<PermissionGroup> tpl = requireGroupRepository().findById(templateGroupId);
            if (tpl.isPresent()) {
                for (GroupPermission gp : loadOrderedGroupPermissions(tpl.get())) {
                    byModule.put(gp.module(), new GroupPermission(0L, 0L, gp.module(), gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete()));
                }
            }
        }

        List<GroupPermission> ordered = new ArrayList<>(AppModule.values().length);
        for (AppModule module : AppModule.values()) {
            ordered.add(byModule.getOrDefault(module, new GroupPermission(0L, 0L, module, false, false, false, false)));
        }
        return ordered;
    }

    private List<GroupPermission> loadOrderedGroupPermissions(PermissionGroup group) {
        Map<AppModule, GroupPermission> byModule = new EnumMap<>(AppModule.class);
        for (GroupPermission gp : requireGroupRepository().findItemsByGroupId(group.id())) {
            byModule.put(gp.module(), gp);
        }
        Role sysRole = resolveSystemRole(group.code());
        List<GroupPermission> ordered = new ArrayList<>(AppModule.values().length);
        for (AppModule module : AppModule.values()) {
            GroupPermission fallback;
            if (sysRole != null) {
                RolePermission def = AppModule.defaultPermission(sysRole, module);
                fallback = new GroupPermission(0L, group.id(), module, def.canView(), def.canCreate(), def.canUpdate(), def.canDelete());
            } else {
                fallback = new GroupPermission(0L, group.id(), module, false, false, false, false);
            }
            ordered.add(byModule.getOrDefault(module, fallback));
        }
        return ordered;
    }

    private List<RolePermission> loadOrderedRolePermissions(Role role) {
        Map<AppModule, RolePermission> byModule = new EnumMap<>(AppModule.class);
        if (groupRepository != null) {
            Optional<PermissionGroup> sysGroup = groupRepository.findByCode(role.name());
            if (sysGroup.isPresent()) {
                for (GroupPermission gp : groupRepository.findItemsByGroupId(sysGroup.get().id())) {
                    byModule.put(gp.module(), new RolePermission(gp.id(), role, gp.module(), gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete()));
                }
            }
        }
        if (byModule.isEmpty()) {
            for (RolePermission rp : permissionRepository.findByRole(role)) {
                byModule.put(rp.module(), rp);
            }
        }
        List<RolePermission> ordered = new ArrayList<>(AppModule.values().length);
        for (AppModule module : AppModule.values()) {
            ordered.add(byModule.getOrDefault(module, AppModule.defaultPermission(role, module)));
        }
        return ordered;
    }

    private PermissionGroupRepository requireGroupRepository() {
        if (groupRepository == null) {
            throw new IllegalStateException("PermissionGroupRepository chưa được cấu hình.");
        }
        return groupRepository;
    }

    public static Role resolveSystemRole(String code) {
        if (code == null) return null;
        for (Role r : Role.values()) {
            if (r.name().equalsIgnoreCase(code.trim())) {
                return r;
            }
        }
        return null;
    }

    private static String validateGroupName(String name) {
        if (name == null || name.isBlank()) {
            throw new ValidationException("Vui lòng nhập tên nhóm quyền.");
        }
        String trimmed = name.trim();
        if (trimmed.length() < 2 || trimmed.length() > 120) {
            throw new ValidationException("Tên nhóm quyền phải từ 2 đến 120 ký tự.");
        }
        return trimmed;
    }

    private static String cleanDescription(String description) {
        if (description == null || description.isBlank()) return null;
        String trimmed = description.trim();
        return trimmed.length() > 255 ? trimmed.substring(0, 255) : trimmed;
    }

    public static Map<AppModule, EnumSet<PermissionAction>> toPermissionMap(List<RolePermission> rows) {
        Map<AppModule, EnumSet<PermissionAction>> map = new EnumMap<>(AppModule.class);
        for (RolePermission rp : rows) {
            map.put(rp.module(), rp.toActionSet());
        }
        return map;
    }

    public static Map<AppModule, EnumSet<PermissionAction>> toGroupPermissionMap(List<GroupPermission> rows) {
        Map<AppModule, EnumSet<PermissionAction>> map = new EnumMap<>(AppModule.class);
        for (GroupPermission gp : rows) {
            map.put(gp.module(), gp.toActionSet());
        }
        return map;
    }

    private static Map<String, String> summarizeRole(List<RolePermission> rows) {
        Map<String, String> summary = new LinkedHashMap<>();
        for (RolePermission rp : rows) {
            summary.put(rp.module().name(), flags(rp.canView(), rp.canCreate(), rp.canUpdate(), rp.canDelete()));
        }
        return summary;
    }

    private static Map<String, String> summarizeGroup(List<GroupPermission> rows) {
        Map<String, String> summary = new LinkedHashMap<>();
        for (GroupPermission gp : rows) {
            summary.put(gp.module().name(), flags(gp.canView(), gp.canCreate(), gp.canUpdate(), gp.canDelete()));
        }
        return summary;
    }

    private static String flags(boolean v, boolean c, boolean u, boolean d) {
        StringBuilder sb = new StringBuilder();
        if (v) sb.append("V");
        if (c) sb.append("C");
        if (u) sb.append("U");
        if (d) sb.append("D");
        return sb.isEmpty() ? "-" : sb.toString();
    }
}
