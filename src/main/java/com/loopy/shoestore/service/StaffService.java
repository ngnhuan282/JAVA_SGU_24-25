package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.AccountRepository;
import com.loopy.shoestore.repository.EmployeeRepository;
import org.mindrot.jbcrypt.BCrypt;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Admin-only service for managing store employees and their login accounts / RBAC roles.
 */
public class StaffService {

    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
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
        this.employeeRepository = employeeRepository;
        this.accountRepository = accountRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
    }

    // --- Employees ---

    public List<Employee> searchEmployees(String keyword, boolean activeOnly) {
        sessionContext.requireRole(Role.ADMIN);
        return employeeRepository.search(keyword, activeOnly);
    }

    public Employee createEmployee(String code, String fullName, String phone, String email, BigDecimal baseSalary) {
        sessionContext.requireRole(Role.ADMIN);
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
        AuthenticatedUser actor = sessionContext.requireRole(Role.ADMIN);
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

    // --- Accounts ---

    public List<Account> listAccounts() {
        sessionContext.requireRole(Role.ADMIN);
        return accountRepository.findAll();
    }

    public Account createAccount(long employeeId, String username, String rawPassword, Role role) {
        sessionContext.requireRole(Role.ADMIN);
        String cleanUsername = ValidationUtils.requireUsername(username);
        ValidationUtils.requirePassword(rawPassword);
        if (role == null) {
            throw new BusinessException("Vui lòng chọn vai trò cho tài khoản.");
        }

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
            long id = accountRepository.create(employeeId, cleanUsername, hash, role);
            auditService.record("ACCOUNT_CREATED", "ACCOUNT", String.valueOf(id), null,
                    Map.of("username", cleanUsername, "employeeCode", employee.code(), "role", role.name()));
            return accountRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.StaffChangedEvent(employee.code()));
        return created;
    }

    public Account updateAccountRoleAndStatus(long accountId, Role newRole, boolean active) {
        AuthenticatedUser actor = sessionContext.requireRole(Role.ADMIN);
        Account existing = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy tài khoản ID=" + accountId));

        if (actor.accountId() == accountId && (!active || newRole != Role.ADMIN)) {
            throw new BusinessException("Không thể tự khóa hoặc hạ quyền tài khoản Quản trị viên đang đăng nhập.");
        }

        Account updated = txManager.executeInTransaction(() -> {
            accountRepository.updateRoleAndActive(accountId, newRole, active);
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

    public void resetPassword(long accountId, String newRawPassword) {
        sessionContext.requireRole(Role.ADMIN);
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
        sessionContext.requireRole(Role.ADMIN);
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
}
