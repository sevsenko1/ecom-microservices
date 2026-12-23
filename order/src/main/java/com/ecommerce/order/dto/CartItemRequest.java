package com.ecommerce.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class CartItemRequest {

    @NotBlank
    private String productId;

    @NotNull // @Positive alone accepts a missing value
    @Positive
    private Integer quantity;
}
