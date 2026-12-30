package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Employee(
        long id,
        String code,
        String fullName,
        String phone,
        String email,
        BigDecimal baseSalary,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
