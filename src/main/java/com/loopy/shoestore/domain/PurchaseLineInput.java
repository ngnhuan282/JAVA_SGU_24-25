package com.loopy.shoestore.domain;

import java.math.BigDecimal;

public record PurchaseLineInput(
        long variantId,
        int quantity,
        BigDecimal importPrice
) {
}
