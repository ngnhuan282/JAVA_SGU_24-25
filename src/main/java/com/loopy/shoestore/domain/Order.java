package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record Order(
        long id,
        String orderCode,
        Long shiftId,
        Long customerId,
        String customerCode,
        String customerName,
        long employeeId,
        String employeeCode,
        String employeeName,
        Long promotionId,
        String promotionCode,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        PaymentMethod paymentMethod,
        BigDecimal cashReceived,
        BigDecimal changeAmount,
        OrderStatus status,
        String note,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<OrderItem> items
) {
    public Order {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public Order withItems(List<OrderItem> loadedItems) {
        return new Order(
                id, orderCode, shiftId, customerId, customerCode, customerName,
                employeeId, employeeCode, employeeName, promotionId, promotionCode,
                subtotal, discountAmount, totalAmount, paymentMethod, cashReceived, changeAmount,
                status, note, createdAt, updatedAt, loadedItems
        );
    }
}
