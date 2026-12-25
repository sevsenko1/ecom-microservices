package com.ecommerce.order.controller;

import com.ecommerce.order.dto.OrderResponse;
import com.ecommerce.order.model.OrderStatus;
import com.ecommerce.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpServerErrorException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web layer tests for {@link OrderController}. OrderService is a mock.
 */
@WebMvcTest(controllers = OrderController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;


    @Test
    void createOrder_success_returns201WithTheOrderId() throws Exception {
        // Given
        OrderResponse order = new OrderResponse(42L, new BigDecimal("21.00"), OrderStatus.CONFIRMED,
                List.of(), LocalDateTime.now());
        when(orderService.createOrder("kc-123")).thenReturn(Optional.of(order));

        // When + Then
        mockMvc.perform(post("/api/orders").header( "X-User-ID" , "kc-123"))
                .andExpect(status().isCreated() )
                .andExpect(jsonPath( "$.id" ).value(42));
    }

    @Test
    void createOrder_emptyCart_returns400() throws Exception {
        // Given
        when(orderService.createOrder("kc-123")).thenReturn( Optional.empty() );

        // When + Then
        mockMvc.perform(post("/api/orders").header("X-User-ID", "kc-123"))
                .andExpect(status().isBadRequest() );
    }

    @Test
    void createOrder_productServiceFails_returns503() throws Exception {
        // Given: product-service answers, but with a 500
        when(orderService.createOrder("kc-123"))
                .thenThrow(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

        // When + Then
        mockMvc.perform(post("/api/orders").header("X-User-ID", "kc-123"))
                .andExpect(status().isServiceUnavailable());
    }
}
