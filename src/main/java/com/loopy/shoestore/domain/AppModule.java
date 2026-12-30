package com.loopy.shoestore.domain;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * Application functional modules governed by dynamic fine-grained RBAC permissions.
 */
public enum AppModule {
    DASHBOARD("Trang chủ & Báo cáo"),
    POS("Bán hàng POS"),
    SHIFT("Ca thu ngân"),
    CATALOG("Sản phẩm & Kho SKU"),
    ORDERS("Hóa đơn & Đổi size"),
    PURCHASE("Phiếu nhập & Thẻ kho"),
    SUPPLIER("Nhà cung cấp"),
    PROMOTION("Khuyến mãi & Voucher"),
    CUSTOMER("Khách hàng"),
    STAFF("Nhân viên & Tài khoản"),
    AUDIT("Nhật ký kiểm toán"),
    PERMISSION("Phân quyền hệ thống");

    private final String displayName;

    AppModule(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static RolePermission defaultPermission(Role role, AppModule module) {
        if (role == Role.ADMIN) {
            return new RolePermission(0L, role, module, true, true, true, true);
        }
        if (role == Role.SALES_STAFF) {
            return switch (module) {
                case DASHBOARD, CATALOG, PROMOTION -> new RolePermission(0L, role, module, true, false, false, false);
                case POS -> new RolePermission(0L, role, module, true, true, false, false);
                case SHIFT, CUSTOMER -> new RolePermission(0L, role, module, true, true, true, false);
                case ORDERS -> new RolePermission(0L, role, module, true, false, true, false);
                default -> new RolePermission(0L, role, module, false, false, false, false);
            };
        }
        // WAREHOUSE_STAFF
        return switch (module) {
            case DASHBOARD, ORDERS, PROMOTION, CUSTOMER -> new RolePermission(0L, role, module, true, false, false, false);
            case CATALOG, PURCHASE, SUPPLIER -> new RolePermission(0L, role, module, true, true, true, true);
            default -> new RolePermission(0L, role, module, false, false, false, false);
        };
    }

    public static Map<AppModule, EnumSet<PermissionAction>> defaultPermissionsFor(Role role) {
        Map<AppModule, EnumSet<PermissionAction>> map = new EnumMap<>(AppModule.class);
        for (AppModule module : values()) {
            map.put(module, defaultPermission(role, module).toActionSet());
        }
        return map;
    }
}
