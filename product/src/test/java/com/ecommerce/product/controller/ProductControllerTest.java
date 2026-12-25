package com.ecommerce.product.controller;

import com.ecommerce.product.dto.ProductResponse;
import com.ecommerce.product.service.InsufficientStockException;
import com.ecommerce.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web layer tests for {@link ProductController}. Only the web part of Spring starts: URLs, JSON and
 * HTTP status codes are real, ProductService is a mock. No database, no config server.
 */
@WebMvcTest(controllers = ProductController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
class ProductControllerTest {

    // MockMvc sends fake HTTP requests to the controller, without a real server or port
    @Autowired
    private MockMvc mockMvc;

    // Like @Mock, but put into Spring so the controller receives it
    @MockitoBean
    private ProductService productService;

    @Test
    void createProduct_returns201AndTheSavedProduct() throws Exception {
        // Given: the service saves the product and gives it id 1
        ProductResponse saved = new ProductResponse();
        saved.setId(1L);
        saved.setName("Kalem");
        saved.setPrice(new BigDecimal("10.50"));
        when(productService.createProduct(any())).thenReturn(saved);

        // When + Then: POST the JSON, expect 201 Created and the product back as JSON
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Kalem", "price": 10.50, "stockQuantity": 5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Kalem"))
                .andExpect(jsonPath("$.price").value(10.50));
    }

    @Test
    void getProductById_unknownProduct_returns404() throws Exception {
        // Given: the service finds nothing
        when(productService.getProductById(99L)).thenReturn(Optional.empty());

        // When + Then
        mockMvc.perform(get("/api/products/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getProductById_notANumber_returns400() throws Exception {
        // When + Then
        mockMvc.perform(get("/api/products/abc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reserveStock_notEnoughStock_returns409() throws Exception {
        // Given: the service says stock is short. reserveStock returns void, so instead of
        // when(...).thenThrow(...) the order is turned around: doThrow(...).when(mock).method(...)
        doThrow(new InsufficientStockException(7L)).when(productService).reserveStock(anyList());

        // When + Then: the exception becomes HTTP 409 Conflict
        mockMvc.perform(post("/api/products/stock/reserve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"productId": 7, "quantity": 3}]
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void reserveStock_negativeQuantity_returns400() throws Exception {
        // Given
        doThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "positive quantity needed"))
                .when(productService).reserveStock(anyList());

        // When + Then
        mockMvc.perform(post("/api/products/stock/reserve" )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"productId": 7, "quantity": -1 }]
                                """))
                .andExpect(status().isBadRequest() );
    }

    @Test
    void createProduct_invalidValues_returns400AndNamesEachField() throws Exception {
        // When + Then
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": " ", "price": -10, "stockQuantity": -1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.price").exists())
                .andExpect(jsonPath("$.errors.stockQuantity").exists());

        verify(productService, never()).createProduct(any());
    }

    @Test
    void createProduct_emptyBody_reportsEveryMissingField() throws Exception {
        // When + Then
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.price").exists())
                .andExpect(jsonPath("$.errors.stockQuantity").exists());
    }

    @Test
    void createProduct_zeroStock_isAccepted() throws Exception {
        // When + Then: a product may be sold out on its first day
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Kalem", "price": 10.50, "stockQuantity": 0}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void updateProduct_withoutStock_isAccepted() throws Exception {
        // Given
        when(productService.updateProduct(any(), any())).thenReturn(Optional.of(new ProductResponse()));

        // When + Then: an update does not touch the stock, so it does not ask for it
        mockMvc.perform(put("/api/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Kalem", "price": 10.50}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void changeStock_unknownProduct_returns404() throws Exception {
        // Given
        when(productService.changeStock(99L, 5)).thenReturn(Optional.empty());

        // When + Then
        mockMvc.perform(patch("/api/products/99/stock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"change": 5}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateProduct_negativePrice_returns400() throws Exception {
        // When + Then
        mockMvc.perform(put("/api/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Kalem", "price": -10, "stockQuantity": 5}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.price").exists());

        verify(productService, never()).updateProduct(any(), any());
    }
}
