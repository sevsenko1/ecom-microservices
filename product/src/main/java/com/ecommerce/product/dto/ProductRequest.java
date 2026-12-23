package com.ecommerce.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.groups.Default;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProductRequest {

    /** Rules that only apply to a new product. */
    public interface OnCreate extends Default {
    }

    @NotBlank
    private String name;

    private String description;

    @NotNull
    @Positive
    private BigDecimal price;

    // Only the starting stock. An update ignores it, see PATCH /api/products/{id}/stock
    @NotNull(groups = OnCreate.class)
    @PositiveOrZero // a product may be sold out
    private Integer stockQuantity;

    private String category;
    private String imageUrl;
}
