package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthenticationException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.GroupPermission;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.domain.RolePermission;
import com.loopy.shoestore.repository.AccountRepository;
import com.loopy.shoestore.repository.PermissionGroupRepository;
import com.loopy.shoestore.repository.RolePermissionRepository;
import org.mindrot.jbcrypt.BCrypt;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Handles BCrypt authentication, session management, password changes,
 * brute-force account lockout protection, and live custom permission-group loading.
 */
public class AuthService {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final int LOCKOUT_DURATION_MINUTES = 15;

    private final AccountRepository accountRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionGroupRepository permissionGroupRepository;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final Clock clock;

    public AuthService(
            AccountRepository accountRepository,
            SessionContext sessionContext,
            AuditService auditService,
            TransactionManager txManager
    ) {
        this(accountRepository, null, null, sessionContext, auditService, txManager, Clock.systemDefaultZone());
    }

    public AuthService(
            AccountRepository accountRepository,
            SessionContext sessionContext,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this(accountRepository, null, null, sessionContext, auditService, txManager, clock);
    }

    public AuthService(
            AccountRepository accountRepository,
            RolePermissionRepository rolePermissionRepository,
            SessionContext sessionContext,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this(accountRepository, rolePermissionRepository, null, sessionContext, auditService, txManager, clock);
    }

    public AuthService(
            AccountRepository accountRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionGroupRepository permissionGroupRepository,
            SessionContext sessionContext,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this.accountRepository = accountRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionGroupRepository = permissionGroupRepository;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.txManager = txManager;
        this.clock = clock;
    }

    public AuthenticatedUser login(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            throw new AuthenticationException("Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.");
        }

        String trimmedUsername = username.trim();
        LocalDateTime now = LocalDateTime.now(clock);

        Account account = accountRepository.findByUsername(trimmedUsername)
                .orElseThrow(() -> new AuthenticationException("Tên đăng nhập hoặc mật khẩu không đúng."));

        if (!account.active() || !account.employeeActive()) {
            throw new AuthenticationException("Tài khoản đã bị vô hiệu hóa. Vui lòng liên hệ Quản trị viên.");
        }

        if (account.isLockedAt(now)) {
            long remainingMinutes = Math.max(1, Duration.between(now, account.lockedUntil()).toMinutes() + 1);
            throw new AuthenticationException(
                    "Tài khoản đang bị tạm khóa do nhập sai mật khẩu quá nhiều lần. Vui lòng thử lại sau "
                            + remainingMinutes + " phút."
            );
        }

        if (!BCrypt.checkpw(rawPassword, account.passwordHash())) {
            int baseAttempts = (account.lockedUntil() != null && !account.lockedUntil().isAfter(now))
                    ? 0
                    : account.failedAttempts();
            int nextAttempts = baseAttempts + 1;
            boolean shouldLock = nextAttempts >= MAX_FAILED_ATTEMPTS;
            LocalDateTime lockedUntil = shouldLock ? now.plusMinutes(LOCKOUT_DURATION_MINUTES) : null;

            txManager.executeInTransactionWithoutResult(() -> {
                accountRepository.recordLoginFailure(account.id(), nextAttempts, lockedUntil);
                if (shouldLock) {
                    auditService.recordForActor(
                            account.id(),
                            account.username(),
                            "ACCOUNT_LOCKED",
                            "ACCOUNT",
                            String.valueOf(account.id()),
                            Map.of("failedAttempts", baseAttempts),
                            Map.of("failedAttempts", nextAttempts, "lockedUntil", lockedUntil.toString())
                    );
                }
            });

            if (shouldLock) {
                throw new AuthenticationException(
                        "Tài khoản đã bị tạm khóa " + LOCKOUT_DURATION_MINUTES
                                + " phút do nhập sai mật khẩu " + MAX_FAILED_ATTEMPTS + " lần liên tiếp."
                );
            }
            int attemptsLeft = MAX_FAILED_ATTEMPTS - nextAttempts;
            throw new AuthenticationException(
                    "Tên đăng nhập hoặc mật khẩu không đúng (còn " + attemptsLeft + " lần thử)."
            );
        }

        String resolvedGroupName = account.effectiveGroupDisplayName();
        if (permissionGroupRepository != null && account.permissionGroupId() != null) {
            Optional<PermissionGroup> grp = permissionGroupRepository.findById(account.permissionGroupId());
            if (grp.isPresent()) {
                if (!grp.get().active()) {
                    throw new AuthenticationException(
                            "Nhóm quyền '" + grp.get().name() + "' của tài khoản này đang bị vô hiệu hóa. Vui lòng liên hệ Quản trị viên."
                    );
                }
                resolvedGroupName = grp.get().name();
            }
        }

        AuthenticatedUser principal = new AuthenticatedUser(
                account.id(),
                account.employeeId(),
                account.employeeCode(),
                account.username(),
                account.employeeFullName(),
                account.role(),
                account.permissionGroupId(),
                resolvedGroupName
        );

        txManager.executeInTransactionWithoutResult(() -> {
            accountRepository.recordLoginSuccess(account.id(), now);
            auditService.recordForActor(
                    account.id(),
                    account.username(),
                    "LOGIN_SUCCESS",
                    "ACCOUNT",
                    String.valueOf(account.id()),
                    null,
                    Map.of(
                            "username", account.username(),
                            "role", account.role().name(),
                            "permissionGroup", principal.effectiveGroupDisplayName()
                    )
            );
        });

        loadSessionPermissions(account, principal);
        return principal;
    }

    private void loadSessionPermissions(Account account, AuthenticatedUser principal) {
        if (permissionGroupRepository != null && account.permissionGroupId() != null) {
            List<GroupPermission> items = permissionGroupRepository.findItemsByGroupId(account.permissionGroupId());
            if (!items.isEmpty()) {
                Map<AppModule, EnumSet<PermissionAction>> map = new EnumMap<>(AppModule.class);
                for (AppModule m : AppModule.values()) {
                    map.put(m, EnumSet.noneOf(PermissionAction.class));
                }
                for (GroupPermission gp : items) {
                    map.put(gp.module(), gp.toActionSet());
                }
                sessionContext.setCurrentUser(principal, map);
                return;
            }
        }

        if (rolePermissionRepository != null) {
            List<RolePermission> dbPerms = rolePermissionRepository.findByRole(account.role());
            Map<AppModule, EnumSet<PermissionAction>> map = new EnumMap<>(AppModule.class);
            for (AppModule m : AppModule.values()) {
                map.put(m, AppModule.defaultPermission(account.role(), m).toActionSet());
            }
            for (RolePermission rp : dbPerms) {
                map.put(rp.module(), rp.toActionSet());
            }
            sessionContext.setCurrentUser(principal, map);
        } else {
            sessionContext.setCurrentUser(principal);
        }
    }

    public void logout() {
        sessionContext.getCurrentUser().ifPresent(user -> {
            auditService.record("LOGOUT", "ACCOUNT", String.valueOf(user.accountId()), null, null);
            sessionContext.clear();
        });
    }

    public void changePassword(String currentPassword, String newPassword) {
        AuthenticatedUser user = sessionContext.requireAuthenticated();
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new ValidationException("Vui lòng nhập mật khẩu hiện tại.");
        }
        ValidationUtils.requirePassword(newPassword);
        if (currentPassword.equals(newPassword)) {
            throw new ValidationException("Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        Account account = accountRepository.findById(user.accountId())
                .orElseThrow(() -> new AuthenticationException("Không tìm thấy tài khoản hiện tại."));

        if (!BCrypt.checkpw(currentPassword, account.passwordHash())) {
            throw new AuthenticationException("Mật khẩu hiện tại không chính xác.");
        }

        String newHash = BCrypt.hashpw(newPassword, BCrypt.gensalt(10));
        txManager.executeInTransactionWithoutResult(() -> {
            accountRepository.updatePasswordHash(account.id(), newHash);
            auditService.record("PASSWORD_CHANGED", "ACCOUNT", String.valueOf(account.id()), null, null);
        });
    }
}
