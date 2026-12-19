package com.ecommerce.product.service;

import com.ecommerce.product.dto.StockItem;
import com.ecommerce.product.model.Product;
import com.ecommerce.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Ten orders for the last unit at the same moment, on a real PostgreSQL container. */
@Testcontainers
@DataJpaTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create"
})
@Import(ProductService.class)
// @DataJpaTest wraps each test in a transaction that is never committed; the other threads would not see the product.
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProductServiceConcurrencyTest {

    private static final int REQUESTS = 10;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:14");

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Test
    void reserveStock_tenRequestsForTheLastUnit_onlyOneSucceeds() throws Exception {
        // Given
        Long id = saveProductWithStock(1);
        CountDownLatch start = new CountDownLatch(1);

        // When
        List<Future<Boolean>> results = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(REQUESTS)) {
            for (int i = 0; i < REQUESTS; i++) {
                results.add(threads.submit(() -> {
                    start.await(); // everyone waits here, then they all start together
                    return tryToReserveOne(id);
                }));
            }
            start.countDown();
        }

        // Then
        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        assertThat(succeeded).isEqualTo(1);
        assertThat(productRepository.findById(id).orElseThrow().getStockQuantity()).isZero();
    }

    private boolean tryToReserveOne(Long productId) {
        try {
            productService.reserveStock(List.of(new StockItem(productId, 1)));
            return true;
        } catch (InsufficientStockException e) {
            return false;
        }
    }

    private Long saveProductWithStock(int stock) {
        Product product = new Product();
        product.setName("Last keyboard");
        product.setPrice(new BigDecimal("10.50"));
        product.setStockQuantity(stock);
        return productRepository.save(product).getId();
    }
}
