package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Input command for creating a POS order.
 */
public record CreateOrderRequest(
        Long customerId,
        PaymentMethod paymentMethod,
        BigDecimal cashReceived,
        String voucherCode,
        String note,
        List<OrderLineInput> items
) {
}
