package com.ecommerce.order.controller;

import com.ecommerce.order.service.CartService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

    @ParameterizedTest
    @ValueSource(ints = {0, -5})
    void addToCart_quantityNotPositive_returns400AndNamesTheField(int quantity) throws Exception {
        // When + Then
        mockMvc.perform(post("/api/cart").header("X-User-ID", "kc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId": "2", "quantity": %d}
                                """.formatted(quantity)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());

        // ...and the service was never asked
        verify(cartService, never()).addToCart(any(), any());
    }

    @Test
    void addToCart_emptyBody_reportsEveryMissingField() throws Exception {
        // When + Then
        mockMvc.perform(post("/api/cart").header("X-User-ID", "kc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.productId").exists())
                .andExpect(jsonPath("$.errors.quantity").exists());
    }

    @Test
    void addToCart_validRequest_returns201() throws Exception {
        // Given
        when(cartService.addToCart(any(), any())).thenReturn(true);

        // When + Then
        mockMvc.perform(post("/api/cart").header("X-User-ID", "kc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId": "2", "quantity": 1}
                                """))
                .andExpect(status().isCreated());
    }
}
