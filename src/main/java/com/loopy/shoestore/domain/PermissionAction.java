package com.loopy.shoestore.domain;

/**
 * Granular CRUD actions enforced dynamically per role and module.
 */
public enum PermissionAction {
    VIEW("Xem"),
    CREATE("Thêm"),
    UPDATE("Sửa"),
    DELETE("Xóa");

    private final String displayName;

    PermissionAction(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
