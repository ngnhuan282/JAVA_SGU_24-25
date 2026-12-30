package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Category(
        long id,
        String name,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    @Override
    public String toString() {
        return name;
    }
}
