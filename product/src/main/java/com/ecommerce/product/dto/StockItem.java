package com.ecommerce.product.dto;

/** One line of a stock reservation: how many units of a product to take or give back. */
public record StockItem(Long productId, Integer quantity) {
}
