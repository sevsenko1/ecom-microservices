package com.ecommerce.order.controller;

import com.ecommerce.order.dto.OrderResponse;
import com.ecommerce.order.service.OrderService;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;


@RestController
@RequiredArgsConstructor
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;

    /** The caller's own orders. The user id comes from the header the gateway sets, never from the URL. */
    @GetMapping
    public ResponseEntity<List<OrderResponse>> getOrders(@Parameter(hidden = true) @RequestHeader("X-User-ID") String userId){
        return ResponseEntity.ok(orderService.getOrders(userId));
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @Parameter(hidden = true) @RequestHeader("X-User-ID") String userId){
        return orderService.createOrder(userId)
                .map(orderResponse -> new ResponseEntity<>(orderResponse, HttpStatus.CREATED))
                .orElseGet(()-> ResponseEntity.badRequest().build());
    }
}
