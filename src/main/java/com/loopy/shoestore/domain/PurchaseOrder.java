package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseOrder(
        long id,
        String poCode,
        long supplierId,
        String supplierCode,
        String supplierName,
        long employeeId,
        String employeeCode,
        String employeeName,
        BigDecimal totalAmount,
        PurchaseOrderStatus status,
        String note,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        LocalDateTime updatedAt,
        List<PurchaseOrderItem> items
) {
    public PurchaseOrder {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public PurchaseOrder withItems(List<PurchaseOrderItem> loadedItems) {
        return new PurchaseOrder(
                id, poCode, supplierId, supplierCode, supplierName,
                employeeId, employeeCode, employeeName, totalAmount,
                status, note, createdAt, completedAt, updatedAt, loadedItems
        );
    }
}
