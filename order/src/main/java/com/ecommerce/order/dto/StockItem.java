package com.ecommerce.order.dto;

/** One line of a stock reservation sent to product-service. */
public record StockItem(String productId, Integer quantity) {
}
