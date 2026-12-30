package com.loopy.shoestore.domain;

public enum Role {
    ADMIN("Quản trị viên"),
    SALES_STAFF("Nhân viên bán hàng"),
    WAREHOUSE_STAFF("Nhân viên kho");

    private final String displayName;

    Role(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
