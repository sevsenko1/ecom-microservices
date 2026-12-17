package com.ecommerce.order.service;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.clients.UserServiceClient;
import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.dto.ProductResponse;
import com.ecommerce.order.dto.UserResponse;
import com.ecommerce.order.model.CartItem;
import com.ecommerce.order.repository.CartItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CartService}: no Spring, no database, no other services.
 * Everything CartService talks to is replaced by a Mockito mock.
 */
@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final String USER_ID = "keycloak-user-1";
    private static final String PRODUCT_ID = "42";

    @Mock
    private CartItemRepository cartItemRepository;
    @Mock
    private ProductServiceClient productServiceClient;
    @Mock
    private UserServiceClient userServiceClient;

    @InjectMocks
    private CartService cartService;

    @Test
    void addToCart_newItem_usesTheProductsRealPrice() {
        // Given: the product costs 10.50 and 5 are in stock, the user exists, the cart is empty
        when(productServiceClient.getProductDetails(PRODUCT_ID)).thenReturn(product("10.50", 5));
        when(userServiceClient.getUserDetails(USER_ID)).thenReturn(new UserResponse());
        when(cartItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID)).thenReturn(null);

        // When: the user adds 2 of them
        boolean added = cartService.addToCart(USER_ID, request(2));

        // Then: the saved cart item has the real unit price, not the old fixed 1000.00
        assertThat(added).isTrue();
        ArgumentCaptor<CartItem> saved = ArgumentCaptor.forClass(CartItem.class);
        verify(cartItemRepository).save(saved.capture());
        assertThat(saved.getValue().getPrice()).isEqualByComparingTo("10.50");
        assertThat(saved.getValue().getQuantity()).isEqualTo(2);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
    }

    @Test
    void addToCart_itemAlreadyInCart_addsQuantityAndRefreshesPrice() {
        // Given: the cart already holds 1 of the product, saved when it cost 9.00; now it costs 10.50
        CartItem existing = new CartItem();
        existing.setUserId(USER_ID);
        existing.setProductId(PRODUCT_ID);
        existing.setQuantity(1);
        existing.setPrice(new BigDecimal("9.00"));

        when(productServiceClient.getProductDetails(PRODUCT_ID)).thenReturn(product("10.50", 5));
        when(userServiceClient.getUserDetails(USER_ID)).thenReturn(new UserResponse());
        when(cartItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID)).thenReturn(existing);

        // When
        boolean added = cartService.addToCart(USER_ID, request(2));

        // Then: 1 + 2 = 3, and the price follows the product
        assertThat(added).isTrue();
        verify(cartItemRepository).save(existing);
        assertThat(existing.getQuantity()).isEqualTo(3);
        assertThat(existing.getPrice()).isEqualByComparingTo("10.50");
    }

    @Test
    void addToCart_notEnoughStock_returnsFalseAndSavesNothing() {
        // Given: only 2 in stock. The user exists, so stock is the only reason to refuse.
        // lenient(): when stock is short the code never asks for the user, and that is fine.
        when(productServiceClient.getProductDetails(PRODUCT_ID)).thenReturn(product("10.50", 2));
        lenient().when(userServiceClient.getUserDetails(USER_ID)).thenReturn(new UserResponse());

        // When: the user asks for 5
        boolean added = cartService.addToCart(USER_ID, request(5));

        // Then: refused, and nothing is written to the cart
        assertThat(added).isFalse();
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void addToCart_userNotFound_returnsFalseAndSavesNothing() {
        // Given: enough stock, but user-service does not know this user
        when(productServiceClient.getProductDetails(PRODUCT_ID)).thenReturn(product("10.50", 5));
        when(userServiceClient.getUserDetails(USER_ID)).thenReturn(null);

        // When
        boolean added = cartService.addToCart(USER_ID, request(3));

        // Then: refused, and nothing is written to the cart
        assertThat(added).isFalse();
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void deleteItemFromCart_itemInCart_deletesItAndReturnsTrue() {
        // Given: the cart holds this product
        CartItem existing = new CartItem();
        when(cartItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID)).thenReturn( existing );

        // When
        boolean deleted = cartService.deleteItemFromCart(USER_ID, PRODUCT_ID);

        // Then
        assertThat(deleted).isTrue() ;
        verify(cartItemRepository).delete( existing );
    }

    @Test
    void deleteItemFromCart_itemNotInCart_returnsFalseAndDeletesNothing() {
        // Given: the cart does not hold this product
        when(cartItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID)).thenReturn(null );

        // When
        boolean deleted = cartService.deleteItemFromCart(USER_ID, PRODUCT_ID);

        // Then
        assertThat(deleted).isFalse() ;
        verify(cartItemRepository, never()).delete(any());
    }

    // ---- helpers: keep the tests short and readable ----

    private static ProductResponse product(String price, int stock) {
        ProductResponse product = new ProductResponse();
        product.setId(Long.valueOf(PRODUCT_ID));
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        return product;
    }

    private static CartItemRequest request(int quantity) {
        CartItemRequest request = new CartItemRequest();
        request.setProductId(PRODUCT_ID);
        request.setQuantity(quantity);
        return request;
    }
}
