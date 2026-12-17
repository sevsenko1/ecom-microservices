package com.ecommerce.order.controller;

import com.ecommerce.order.service.CartService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web layer tests for {@link CartController}. CartService is a mock.
 */
@WebMvcTest(controllers = CartController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CartService cartService;


    @Test
    void addToCart_withoutUserIdHeader_returns400AndNeverCallsTheService() throws Exception {
        // When + Then
        mockMvc.perform(post("/api/cart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId": "2", "quantity": 1}
                                """))
                .andExpect(status().isBadRequest() );

        // ...and the service was never asked
        verify(cartService, never() ).addToCart(anyString(), any());
    }
}
