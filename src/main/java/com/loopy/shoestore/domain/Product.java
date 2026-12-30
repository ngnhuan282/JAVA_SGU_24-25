package com.loopy.shoestore.domain;

import java.time.LocalDateTime;

public record Product(
        long id,
        String code,
        String name,
        long brandId,
        String brandName,
        long categoryId,
        String categoryName,
        String material,
        String style,
        String description,
        String imagePath,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
