package com.ecommerce.order.service;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.clients.UserServiceClient;
import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.dto.ProductResponse;
import com.ecommerce.order.dto.UserResponse;
import com.ecommerce.order.model.CartItem;

import com.ecommerce.order.repository.CartItemRepository;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CartService {


    private final CartItemRepository cartItemRepository;
    private final ProductServiceClient productServiceClient;
    private final UserServiceClient userServiceClient;
    int attempt=0;
    public List<CartItem> getCart(String userId) {

        return cartItemRepository.findByUserId(userId);
    }

    //@CircuitBreaker(name="productService",fallbackMethod = "addToCartFallBack")
    @Retry(name="retryBreaker",fallbackMethod = "addToCartFallBack")
    public boolean addToCart(String userId, CartItemRequest request) {
        System.out.println("ATTEMPT COUNT: "+ ++attempt);

// validation part
        ProductResponse productResponse =productServiceClient.getProductDetails(request.getProductId());
        if(productResponse== null || productResponse.getStockQuantity()< request.getQuantity()) {
            log.warn("Cannot add to cart: product {} not found or not enough stock", request.getProductId());
            return false;
        }

        UserResponse userResponse= userServiceClient.getUserDetails(userId);
        if(userResponse== null) {
            log.warn("Cannot add to cart: no user with keycloak id {}", userId);
            return false;
        }

        // the price is the unit price, refreshed from product-service
        cartItemRepository.addQuantity(userId, request.getProductId(), request.getQuantity(), productResponse.getPrice());
        return true;
    }

    public boolean addToCartFallBack(String userId,
                                     CartItemRequest request,Exception exception){
        //System.out.println("FALLBACK CALLED!");
        exception.printStackTrace();
        return false;
    }

    public boolean deleteItemFromCart(String userId, String productId) {
        // validate
      CartItem  cartItem =cartItemRepository.findByUserIdAndProductId(userId,productId);

        if(cartItem!=null){
            cartItemRepository.delete(cartItem);
        return true;}


        return false;
    }

    /** The cart, locked until the caller's transaction ends, so that only one order can be made from it. */
    public List<CartItem> getCartForOrder(String userId) {
        return cartItemRepository.findByUserIdForUpdate(userId);
    }

    /** Removes only the given lines: a product added while the order was being placed stays in the cart. */
    public void removeItems(List<CartItem> items) {
        cartItemRepository.deleteAll(items);
    }
}
