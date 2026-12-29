package com.loopy.shoestore.config;

import com.loopy.shoestore.common.AuthenticationException;
import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Role;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the currently signed-in user for the desktop application session
 * and enforces Role-Based Access Control (RBAC).
 */
public class SessionContext {

    private final AtomicReference<AuthenticatedUser> currentUser = new AtomicReference<>();

    public void setCurrentUser(AuthenticatedUser user) {
        currentUser.set(user);
    }

    public Optional<AuthenticatedUser> getCurrentUser() {
        return Optional.ofNullable(currentUser.get());
    }

    public boolean isAuthenticated() {
        return currentUser.get() != null;
    }

    public void clear() {
        currentUser.set(null);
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
                    "Tài khoản '" + user.username() + "' (" + user.role().getDisplayName() + ") không có quyền thực hiện thao tác này."
            );
        }
        return user;
    }
}
