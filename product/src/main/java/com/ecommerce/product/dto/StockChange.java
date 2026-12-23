package com.ecommerce.product.dto;

import jakarta.validation.constraints.NotNull;

/** How many units to add to a product's stock, or to take away if negative. */
public record StockChange(@NotNull Integer change) {
}
