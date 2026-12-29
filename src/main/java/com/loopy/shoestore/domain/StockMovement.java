package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record StockMovement(
        long id,
        long variantId,
        String sku,
        String productName,
        String color,
        int size,
        int quantityChange,
        int balanceAfter,
        MovementType movementType,
        String referenceCode,
        String note,
        long createdBy,
        String createdByName,
        LocalDateTime createdAt
) {
}
