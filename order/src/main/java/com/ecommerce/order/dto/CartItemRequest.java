package com.ecommerce.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class CartItemRequest {

    @NotBlank
    @Pattern(regexp = "\\d{0,18}", message = "must be a product id") // an empty value is left to @NotBlank
    private String productId;

    @NotNull // @Positive alone accepts a missing value
    @Positive
    private Integer quantity;
}
