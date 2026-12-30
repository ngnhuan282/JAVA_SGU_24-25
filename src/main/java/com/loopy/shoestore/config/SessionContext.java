package com.loopy.shoestore.config;

import com.loopy.shoestore.common.AuthenticationException;
import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Role;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the currently signed-in user and their live dynamic CRUD permission matrix
 * (loaded from {@code role_permissions} on login and refreshed on permission updates).
 */
public class SessionContext {

    private final AtomicReference<AuthenticatedUser> currentUser = new AtomicReference<>();
    private final AtomicReference<Map<AppModule, EnumSet<PermissionAction>>> permissions = new AtomicReference<>();

    public void setCurrentUser(AuthenticatedUser user) {
        currentUser.set(user);
        permissions.set(null);
    }

    public void setCurrentUser(AuthenticatedUser user, Map<AppModule, EnumSet<PermissionAction>> grantedPermissions) {
        currentUser.set(user);
        setPermissions(grantedPermissions);
    }

    public void setPermissions(Map<AppModule, EnumSet<PermissionAction>> grantedPermissions) {
        if (grantedPermissions == null) {
            permissions.set(null);
            return;
        }
        Map<AppModule, EnumSet<PermissionAction>> copy = new EnumMap<>(AppModule.class);
        for (AppModule module : AppModule.values()) {
            EnumSet<PermissionAction> actions = grantedPermissions.get(module);
            copy.put(module, actions == null || actions.isEmpty()
                    ? EnumSet.noneOf(PermissionAction.class)
                    : EnumSet.copyOf(actions));
        }
        permissions.set(copy);
    }

    public Optional<AuthenticatedUser> getCurrentUser() {
        return Optional.ofNullable(currentUser.get());
    }

    public boolean isAuthenticated() {
        return currentUser.get() != null;
    }

    public void clear() {
        currentUser.set(null);
        permissions.set(null);
    }

    public AuthenticatedUser requireAuthenticated() {
        AuthenticatedUser user = currentUser.get();
        if (user == null) {
            throw new AuthenticationException("Vui lòng đăng nhập để thực hiện thao tác này.");
        }
        return user;
    }

    public AuthenticatedUser requireRole(Role... allowedRoles) {
        AuthenticatedUser user = requireAuthenticated();
        boolean permitted = Arrays.stream(allowedRoles).anyMatch(r -> r == user.role());
        if (!permitted) {
            throw new AuthorizationException(
                    "Tài khoản '" + user.username() + "' (" + user.effectiveGroupDisplayName() + ") không có quyền thực hiện thao tác này."
            );
        }
        return user;
    }

    /**
     * Checks whether the signed-in user currently holds a fine-grained CRUD permission on a module.
     */
    public boolean hasPermission(AppModule module, PermissionAction action) {
        AuthenticatedUser user = currentUser.get();
        if (user == null || module == null || action == null) {
            return false;
        }
        Map<AppModule, EnumSet<PermissionAction>> live = permissions.get();
        if (live != null) {
            EnumSet<PermissionAction> granted = live.get(module);
            return granted != null && granted.contains(action);
        }
        // Seamless fallback for isolated unit tests that set user directly without DB login
        return AppModule.defaultPermission(user.role(), module).allows(action);
    }

    /**
     * Enforces dynamic fine-grained CRUD authorization at the service layer.
     */
    public AuthenticatedUser requirePermission(AppModule module, PermissionAction action) {
        AuthenticatedUser user = requireAuthenticated();
        if (!hasPermission(module, action)) {
            throw new AuthorizationException(
                    "Tài khoản '" + user.username() + "' (" + user.effectiveGroupDisplayName()
                            + ") không có quyền " + action.getDisplayName()
                            + " trong phân hệ '" + module.getDisplayName() + "'."
            );
        }
        return user;
    }
}
