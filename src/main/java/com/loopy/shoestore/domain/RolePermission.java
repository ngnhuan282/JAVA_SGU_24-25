package com.loopy.shoestore.domain;

import java.util.EnumSet;

/**
 * Represents one row of the dynamic Role x Module CRUD permission matrix.
 */
public record RolePermission(
        long id,
        Role role,
        AppModule module,
        boolean canView,
        boolean canCreate,
        boolean canUpdate,
        boolean canDelete
) {
    public boolean allows(PermissionAction action) {
        return switch (action) {
            case VIEW -> canView;
            case CREATE -> canCreate;
            case UPDATE -> canUpdate;
            case DELETE -> canDelete;
        };
    }

    public EnumSet<PermissionAction> toActionSet() {
        EnumSet<PermissionAction> set = EnumSet.noneOf(PermissionAction.class);
        if (canView) set.add(PermissionAction.VIEW);
        if (canCreate) set.add(PermissionAction.CREATE);
        if (canUpdate) set.add(PermissionAction.UPDATE);
        if (canDelete) set.add(PermissionAction.DELETE);
        return set;
    }
}
