package com.loopy.shoestore.domain;

import java.math.BigDecimal;

public record TopSellingProduct(
        long productId,
        String productCode,
        String productName,
        String brandName,
        int unitsSold,
        BigDecimal revenue,
        BigDecimal grossProfit
) {
}
