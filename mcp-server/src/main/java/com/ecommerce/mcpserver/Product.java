package com.ecommerce.mcpserver;

import java.math.BigDecimal;

/** What the assistant gets to see of a product. */
public record Product(Long id, String name, String description, BigDecimal price, Integer stockQuantity, String category) {
}
