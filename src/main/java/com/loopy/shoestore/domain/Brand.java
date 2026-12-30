package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Brand(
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
