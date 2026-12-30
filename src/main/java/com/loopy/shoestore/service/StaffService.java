package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.AccountRepository;
import com.loopy.shoestore.repository.EmployeeRepository;
import com.loopy.shoestore.repository.PermissionGroupRepository;
import org.mindrot.jbcrypt.BCrypt;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Service for managing store employees, login accounts, and dynamic permission group assignments.
 */
public class StaffService {

    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
    private final PermissionGroupRepository permissionGroupRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;

    public StaffService(
            EmployeeRepository employeeRepository,
            AccountRepository accountRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this(employeeRepository, accountRepository, null, txManager, sessionContext, auditService, eventBus);
    }

    public StaffService(
            EmployeeRepository employeeRepository,
            AccountRepository accountRepository,
            PermissionGroupRepository permissionGroupRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this.employeeRepository = employeeRepository;
        this.accountRepository = accountRepository;
        this.permissionGroupRepository = permissionGroupRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
    }

    // --- Employees ---

    public List<Employee> searchEmployees(String keyword, boolean activeOnly) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.VIEW);
        return employeeRepository.search(keyword, activeOnly);
    }

    public Employee createEmployee(String code, String fullName, String phone, String email, BigDecimal baseSalary) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requirePersonName(fullName, "Họ tên nhân viên");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanEmail = ValidationUtils.validateOptionalEmail(email);
        ValidationUtils.requireNonNegativeAmount(baseSalary, "Lương cơ bản");

        String finalCode = (code == null || code.isBlank()) ? employeeRepository.nextEmployeeCode() : code.trim().toUpperCase();
        employeeRepository.findByCode(finalCode).ifPresent(e -> {
            throw new DuplicateResourceException("Mã nhân viên '" + finalCode + "' đã tồn tại.");
        });
        employeeRepository.findByPhone(cleanPhone).ifPresent(e -> {
            throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã được sử dụng.");
        });
        if (cleanEmail != null) {
            employeeRepository.findByEmailIgnoreCase(cleanEmail).ifPresent(e -> {
                throw new DuplicateResourceException("Email '" + cleanEmail + "' đã được sử dụng.");
            });
        }

        Employee created = txManager.executeInTransaction(() -> {
            long id = employeeRepository.create(finalCode, cleanName, cleanPhone, cleanEmail, baseSalary);
            auditService.record("EMPLOYEE_CREATED", "EMPLOYEE", finalCode, null,
                    Map.of("code", finalCode, "fullName", cleanName, "baseSalary", baseSalary));
            return employeeRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(finalCode));
        return created;
    }

    public Employee updateEmployee(long id, String fullName, String phone, String email, BigDecimal baseSalary, boolean active) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.STAFF, PermissionAction.UPDATE);
        Employee existing = employeeRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhân viên ID=" + id));

        if (!active && actor.employeeId() == id) {
            throw new BusinessException("Không thể tự vô hiệu hóa hồ sơ nhân viên đang đăng nhập.");
        }

        String cleanName = ValidationUtils.requirePersonName(fullName, "Họ tên nhân viên");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanEmail = ValidationUtils.validateOptionalEmail(email);
        ValidationUtils.requireNonNegativeAmount(baseSalary, "Lương cơ bản");

        employeeRepository.findByPhone(cleanPhone)
                .filter(other -> other.id() != id)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã thuộc về nhân viên khác.");
                });
        if (cleanEmail != null) {
            employeeRepository.findByEmailIgnoreCase(cleanEmail)
                    .filter(other -> other.id() != id)
                    .ifPresent(other -> {
                        throw new DuplicateResourceException("Email '" + cleanEmail + "' đã thuộc về nhân viên khác.");
                    });
        }

        Employee updated = txManager.executeInTransaction(() -> {
            employeeRepository.update(id, cleanName, cleanPhone, cleanEmail, baseSalary, active);
            boolean salaryChanged = existing.baseSalary().compareTo(baseSalary) != 0;
            String action = salaryChanged ? "EMPLOYEE_SALARY_UPDATED" : "EMPLOYEE_UPDATED";
            auditService.record(
                    action,
                    "EMPLOYEE",
                    existing.code(),
                    Map.of("fullName", existing.fullName(), "baseSalary", existing.baseSalary(), "active", existing.active()),
                    Map.of("fullName", cleanName, "baseSalary", baseSalary, "active", active)
            );
            return employeeRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.code()));
        return updated;
    }

    public boolean deleteEmployee(long id) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.STAFF, PermissionAction.DELETE);
        Employee existing = employeeRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhân viên ID=" + id));
        if (actor.employeeId() == id) {
            throw new BusinessException("Không thể xóa hồ sơ nhân viên đang đăng nhập.");
        }

        boolean hardDeleted = txManager.executeInTransaction(() -> {
            if (employeeRepository.isReferenced(id)) {
                employeeRepository.setActive(id, false);
                accountRepository.findByEmployeeId(id).ifPresent(acc -> accountRepository.setActive(acc.id(), false));
                auditService.record("EMPLOYEE_DEACTIVATED", "EMPLOYEE", existing.code(),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            employeeRepository.deleteById(id);
            auditService.record("EMPLOYEE_DELETED", "EMPLOYEE", existing.code(),
                    Map.of("code", existing.code(), "fullName", existing.fullName()), null);
            return true;
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.code()));
        return hardDeleted;
    }

    // --- Accounts ---

    public List<Account> listAccounts() {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.VIEW);
        return accountRepository.findAll();
    }

    public Account createAccount(long employeeId, String username, String rawPassword, Role role) {
        if (role == null) {
            throw new BusinessException("Vui lòng chọn vai trò cho tài khoản.");
        }
        Long groupId = (permissionGroupRepository != null)
                ? permissionGroupRepository.findByCode(role.name()).map(PermissionGroup::id).orElse(null)
                : null;
        return createAccountInternal(employeeId, username, rawPassword, role, groupId, role.getDisplayName());
    }

    /**
     * Creates a login account assigned directly to any dynamic PermissionGroup (system or custom).
     */
    public Account createAccountWithGroup(long employeeId, String username, String rawPassword, long permissionGroupId) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.CREATE);
        if (permissionGroupRepository == null) {
            throw new IllegalStateException("PermissionGroupRepository chưa được cấu hình.");
        }
        PermissionGroup group = permissionGroupRepository.findById(permissionGroupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + permissionGroupId));
        if (!group.active()) {
            throw new BusinessException("Nhóm quyền '" + group.name() + "' đang bị vô hiệu hóa.");
        }
        Role baseRole = resolveBaseRoleForGroup(group);
        return createAccountInternal(employeeId, username, rawPassword, baseRole, group.id(), group.name());
    }

    private Account createAccountInternal(
            long employeeId, String username, String rawPassword, Role role, Long permissionGroupId, String groupLabel
    ) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.CREATE);
        String cleanUsername = ValidationUtils.requireUsername(username);
        ValidationUtils.requirePassword(rawPassword);

        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhân viên ID=" + employeeId));

        accountRepository.findByEmployeeId(employeeId).ifPresent(a -> {
            throw new DuplicateResourceException("Nhân viên '" + employee.code() + "' đã có tài khoản đăng nhập.");
        });
        accountRepository.findByUsername(cleanUsername).ifPresent(a -> {
            throw new DuplicateResourceException("Tên đăng nhập '" + cleanUsername + "' đã tồn tại.");
        });

        String hash = BCrypt.hashpw(rawPassword, BCrypt.gensalt(10));
        Account created = txManager.executeInTransaction(() -> {
            long id = (permissionGroupId != null)
                    ? accountRepository.create(employeeId, cleanUsername, hash, role, permissionGroupId)
                    : accountRepository.create(employeeId, cleanUsername, hash, role);
            auditService.record("ACCOUNT_CREATED", "ACCOUNT", String.valueOf(id), null,
                    Map.of("username", cleanUsername, "employeeCode", employee.code(),
                            "role", role.name(), "permissionGroup", groupLabel));
            return accountRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(employee.code()));
        return created;
    }

    public Account updateAccountRoleAndStatus(long accountId, Role newRole, boolean active) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.STAFF, PermissionAction.UPDATE);
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));

        if (actor.accountId() == accountId && (!active || newRole != Role.ADMIN)) {
            throw new BusinessException("Không thể tự khóa hoặc hạ quyền tài khoản Quản trị viên đang đăng nhập.");
        }

        Long mappedGroupId = (permissionGroupRepository != null)
                ? permissionGroupRepository.findByCode(newRole.name()).map(PermissionGroup::id).orElse(existing.permissionGroupId())
                : existing.permissionGroupId();

        Account updated = txManager.executeInTransaction(() -> {
            if (mappedGroupId != null) {
                accountRepository.updateRoleGroupAndActive(accountId, newRole, mappedGroupId, active);
            } else {
                accountRepository.updateRoleAndActive(accountId, newRole, active);
            }
            auditService.record(
                    "ACCOUNT_UPDATED",
                    "ACCOUNT",
                    String.valueOf(accountId),
                    Map.of("role", existing.role().name(), "active", existing.active()),
                    Map.of("role", newRole.name(), "active", active)
            );
            return accountRepository.findById(accountId).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.employeeCode()));
        return updated;
    }

    /**
     * Reassigns an account to any active dynamic PermissionGroup (system or custom) and updates its active state.
     */
    public Account updateAccountGroupAndStatus(long accountId, long permissionGroupId, boolean active) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.STAFF, PermissionAction.UPDATE);
        if (permissionGroupRepository == null) {
            throw new IllegalStateException("PermissionGroupRepository chưa được cấu hình.");
        }
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));
        PermissionGroup targetGroup = permissionGroupRepository.findById(permissionGroupId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhóm quyền ID=" + permissionGroupId));
        if (!targetGroup.active()) {
            throw new BusinessException("Nhóm quyền '" + targetGroup.name() + "' đang bị vô hiệu hóa.");
        }

        Role resolvedRole = resolveBaseRoleForGroup(targetGroup);
        if (actor.accountId() == accountId && (!active || !"ADMIN".equalsIgnoreCase(targetGroup.code()))) {
            throw new BusinessException("Không thể tự khóa hoặc đổi nhóm quyền của tài khoản Quản trị viên đang đăng nhập.");
        }

        Account updated = txManager.executeInTransaction(() -> {
            accountRepository.updateRoleGroupAndActive(accountId, resolvedRole, targetGroup.id(), active);
            auditService.record(
                    "ACCOUNT_UPDATED",
                    "ACCOUNT",
                    String.valueOf(accountId),
                    Map.of("permissionGroup", existing.effectiveGroupDisplayName(), "active", existing.active()),
                    Map.of("permissionGroup", targetGroup.name(), "groupCode", targetGroup.code(), "active", active)
            );
            return accountRepository.findById(accountId).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.employeeCode()));
        return updated;
    }

    public void resetPassword(long accountId, String newRawPassword) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.UPDATE);
        ValidationUtils.requirePassword(newRawPassword);
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));

        String hash = BCrypt.hashpw(newRawPassword, BCrypt.gensalt(10));
        txManager.executeInTransactionWithoutResult(() -> {
            accountRepository.updatePasswordHash(accountId, hash);
            accountRepository.unlockAccount(accountId);
            auditService.record("PASSWORD_RESET", "ACCOUNT", String.valueOf(accountId),
                    null, Map.of("username", existing.username()));
        });
    }

    public void unlockAccount(long accountId) {
        sessionContext.requirePermission(AppModule.STAFF, PermissionAction.UPDATE);
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));

        txManager.executeInTransactionWithoutResult(() -> {
            accountRepository.unlockAccount(accountId);
            auditService.record("ACCOUNT_UNLOCKED", "ACCOUNT", String.valueOf(accountId),
                    Map.of("failedAttempts", existing.failedAttempts()),
                    Map.of("failedAttempts", 0));
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.employeeCode()));
    }

    public boolean deleteAccount(long accountId) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.STAFF, PermissionAction.DELETE);
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));
        if (actor.accountId() == accountId) {
            throw new BusinessException("Không thể xóa tài khoản đang đăng nhập.");
        }

        boolean hardDeleted = txManager.executeInTransaction(() -> {
            if (accountRepository.isReferenced(accountId)) {
                accountRepository.setActive(accountId, false);
                auditService.record("ACCOUNT_DEACTIVATED", "ACCOUNT", String.valueOf(accountId),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            accountRepository.deleteById(accountId);
            auditService.record("ACCOUNT_DELETED", "ACCOUNT", String.valueOf(accountId),
                    Map.of("username", existing.username(), "permissionGroup", existing.effectiveGroupDisplayName()), null);
            return true;
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(existing.employeeCode()));
        return hardDeleted;
    }

    private static Role resolveBaseRoleForGroup(PermissionGroup group) {
        if ("ADMIN".equalsIgnoreCase(group.code())) return Role.ADMIN;
        if ("WAREHOUSE_STAFF".equalsIgnoreCase(group.code())) return Role.WAREHOUSE_STAFF;
        return Role.SALES_STAFF;
    }
}
