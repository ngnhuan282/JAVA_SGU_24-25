package com.loopy.shoestore.common;

import java.util.List;

/**
 * Immutable paginated query result.
 */
public record PageResult<T>(
        List<T> items,
        long totalElements,
        int page,
        int size
) {
    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size <= 0) {
            throw new IllegalArgumentException("size must be > 0");
        }
    }

    public int totalPages() {
        if (totalElements <= 0) {
            return 0;
        }
        return (int) Math.ceil((double) totalElements / size);
    }

    public boolean hasNext() {
        return page + 1 < totalPages();
    }

    public boolean hasPrevious() {
        return page > 0;
    }
}
