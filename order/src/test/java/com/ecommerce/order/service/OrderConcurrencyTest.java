package com.ecommerce.order.service;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.clients.UserServiceClient;
import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.dto.ProductResponse;
import com.ecommerce.order.dto.UserResponse;
import com.ecommerce.order.model.CartItem;
import com.ecommerce.order.repository.CartItemRepository;
import com.ecommerce.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Requests of one user that arrive at the same moment, on a real PostgreSQL container.
 * The other services and Kafka are mocks.
 */
@Testcontainers
@DataJpaTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create"
})
@Import({CartService.class, OrderService.class})
// @DataJpaTest wraps each test in a transaction that is never committed; the other threads would not see the cart.
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderConcurrencyTest {

    private static final String USER_ID = "keycloak-user-1";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:14");

    @Autowired
    private CartService cartService;
    @Autowired
    private OrderService orderService;
    @Autowired
    private CartItemRepository cartItemRepository;
    @Autowired
    private OrderRepository orderRepository;

    @MockitoBean
    private ProductServiceClient productServiceClient;
    @MockitoBean
    private UserServiceClient userServiceClient;
    @MockitoBean
    private StreamBridge streamBridge;

    @BeforeEach
    void emptyDatabaseAndProductsInStock() {
        orderRepository.deleteAll();
        cartItemRepository.deleteAll();

        ProductResponse product = new ProductResponse();
        product.setPrice(new BigDecimal("10.50"));
        product.setStockQuantity(100);
        when(productServiceClient.getProductDetails(anyString())).thenReturn(product);
        when(userServiceClient.getUserDetails(USER_ID)).thenReturn(new UserResponse());
        when(productServiceClient.reserveStock(anyList())).thenReturn(ResponseEntity.noContent().build());
    }

    @Test
    void addToCart_sameProductFiveTimesAtOnce_makesOneLineWithTheSum() throws Exception {
        // When
        atTheSameMoment(5, () -> cartService.addToCart(USER_ID, request("1", 1)));

        // Then
        List<CartItem> cart = cartService.getCart(USER_ID);
        assertThat(cart).hasSize(1);
        assertThat(cart.get(0).getQuantity()).isEqualTo(5);
    }

    @Test
    void addToCart_itemAlreadyInCart_addsQuantityAndRefreshesPrice() {
        // Given: 1 in the cart at 10.50, then the price goes up
        cartService.addToCart(USER_ID, request("1", 1));
        ProductResponse dearer = new ProductResponse();
        dearer.setPrice(new BigDecimal("12.00"));
        dearer.setStockQuantity(100);
        when(productServiceClient.getProductDetails("1")).thenReturn(dearer);

        // When
        cartService.addToCart(USER_ID, request("1", 2));

        // Then: 1 + 2 = 3, and the price follows the product
        List<CartItem> cart = cartService.getCart(USER_ID);
        assertThat(cart).hasSize(1);
        assertThat(cart.get(0).getQuantity()).isEqualTo(3);
        assertThat(cart.get(0).getPrice()).isEqualByComparingTo("12.00");
    }

    @Test
    void createOrder_doubleClick_makesOneOrderAndTakesStockOnce() throws Exception {
        // Given: product-service answers slowly, so both requests are inside createOrder together
        cartService.addToCart(USER_ID, request("1", 2));
        when(productServiceClient.reserveStock(anyList())).thenAnswer(call -> {
            Thread.sleep(500);
            return ResponseEntity.noContent().build();
        });

        // When
        atTheSameMoment(2, () -> orderService.createOrder(USER_ID));

        // Then
        assertThat(orderRepository.count()).isEqualTo(1);
        verify(productServiceClient, times(1)).reserveStock(anyList());
        assertThat(cartService.getCart(USER_ID)).isEmpty();
    }

    @Test
    void createOrder_productAddedMeanwhile_staysInTheCart() {
        // Given: while product 1 is being ordered, another tab adds product 2
        cartService.addToCart(USER_ID, request("1", 1));
        when(productServiceClient.reserveStock(anyList())).thenAnswer(call -> {
            CompletableFuture.runAsync(() -> cartService.addToCart(USER_ID, request("2", 1)))
                    .get(10, TimeUnit.SECONDS);
            return ResponseEntity.noContent().build();
        });

        // When
        orderService.createOrder(USER_ID);

        // Then: it was not in the order, so it must not disappear
        assertThat(cartService.getCart(USER_ID)).extracting(CartItem::getProductId).containsExactly("2");
    }

    /** Runs the same request on several threads that all start together, and waits for them. */
    private static void atTheSameMoment(int requests, Callable<?> request) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                results.add(threads.submit(() -> {
                    start.await();
                    return request.call();
                }));
            }
            start.countDown();
        }
        for (Future<?> result : results) {
            result.get(30, TimeUnit.SECONDS); // rethrows whatever failed in the thread
        }
    }

    private static CartItemRequest request(String productId, int quantity) {
        CartItemRequest request = new CartItemRequest();
        request.setProductId(productId);
        request.setQuantity(quantity);
        return request;
    }
}
