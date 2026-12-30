package com.loopy.shoestore.event;

import com.loopy.shoestore.domain.Role;

/**
 * Domain change events published through AppEventBus.
 */
public final class AppEvents {

    private AppEvents() {
    }

    public record CatalogChangedEvent(String reason) {
    }

    public record InventoryChangedEvent(String reason) {
    }

    public record OrderChangedEvent(String orderCode) {
    }

    public record ShiftChangedEvent(String shiftCode) {
    }

    public record CustomerChangedEvent(String customerCode) {
    }

    public record StaffChangedEvent(String employeeCode) {
    }

    public record PermissionsChangedEvent(Role role, Long permissionGroupId) {
        public PermissionsChangedEvent(Role role) {
            this(role, null);
        }
    }
}
