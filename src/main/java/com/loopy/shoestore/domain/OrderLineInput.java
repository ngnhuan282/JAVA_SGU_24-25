package com.loopy.shoestore.domain;

public record OrderLineInput(
        long variantId,
        int quantity
) {
}
