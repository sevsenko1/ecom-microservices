package com.ecommerce.order.controller;


import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.model.CartItem;
import com.ecommerce.order.service.CartService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// CARTItem added, user product associated accordingly,
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @PostMapping
    public ResponseEntity<String> addToCart(@Parameter(hidden = true) @RequestHeader("X-User-ID") String userId,
                                         @Valid @RequestBody CartItemRequest request){

        if(!cartService.addToCart(userId,request)){
            return ResponseEntity.badRequest().body("Not able to complete the request!");
        }
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/items/{productId}")
    public ResponseEntity<Void> removeFromCart(
            @Parameter(hidden = true) @RequestHeader("X-User-ID") String userId,
            @PathVariable String productId
    ){
        boolean deleted= cartService.deleteItemFromCart(userId,productId);

        return deleted ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();

    }

    @GetMapping ()
    public ResponseEntity<List<CartItem>> getCart(@Parameter(hidden = true) @RequestHeader("X-User-ID") String userId){
        return  ResponseEntity.ok(cartService.getCart(userId));


    }



}
