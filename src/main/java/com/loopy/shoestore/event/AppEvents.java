package com.loopy.shoestore.event;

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
}
