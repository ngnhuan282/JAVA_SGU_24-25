package com.loopy.shoestore.domain;

import java.util.List;

/**
 * Result of bulk generating Color x Size variants for a shoe model.
 */
public record BulkVariantGenerationResult(
        List<ProductVariant> createdVariants,
        int skippedDuplicates
) {
    public int createdCount() {
        return createdVariants.size();
    }
}
