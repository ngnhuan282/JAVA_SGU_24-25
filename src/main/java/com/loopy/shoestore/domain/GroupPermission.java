package com.loopy.shoestore.domain;

import java.util.EnumSet;

/**
 * Represents one row of a Permission Group's CRUD matrix for a specific {@link AppModule}.
 */
public record GroupPermission(
        long id,
        long groupId,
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
