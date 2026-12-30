package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Customer(
        long id,
        String code,
        String fullName,
        String phone,
        String address,
        int loyaltyPoints,
        CustomerTier tier,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
