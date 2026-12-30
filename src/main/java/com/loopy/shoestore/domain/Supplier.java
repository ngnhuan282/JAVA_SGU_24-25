package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Supplier(
        long id,
        String code,
        String name,
        String phone,
        String address,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    @Override
    public String toString() {
        return code + " - " + name;
    }
}
