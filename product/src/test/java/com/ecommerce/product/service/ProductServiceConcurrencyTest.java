package com.ecommerce.product.service;

import com.ecommerce.product.dto.ProductRequest;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sales that happen at the same moment as another order or a product edit, on a real PostgreSQL container. */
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

    @Test
    void updateProduct_stockSoldWhileEditing_keepsTheSale() {
        // Given: the seller opens the edit form, it shows the current stock
        Long id = saveProductWithStock(10);
        ProductRequest form = new ProductRequest();
        form.setName("New name");
        form.setPrice(new BigDecimal("12.00"));
        form.setStockQuantity(10);

        // ...and a customer buys 4 before the form is saved
        productService.reserveStock(List.of(new StockItem(id, 4)));

        // When
        productService.updateProduct(id, form);

        // Then
        Product saved = productRepository.findById(id).orElseThrow();
        assertThat(saved.getName()).isEqualTo("New name");
        assertThat(saved.getStockQuantity()).isEqualTo(6);
    }

    @Test
    void save_productReadBeforeASale_keepsTheSale() {
        // Given: update and delete read the product first; a customer buys 4 right after that read
        Long id = saveProductWithStock(10);
        Product readBeforeTheSale = productRepository.findById(id).orElseThrow();
        productService.reserveStock(List.of(new StockItem(id, 4)));

        // When
        readBeforeTheSale.setActive(false);
        productRepository.save(readBeforeTheSale);

        // Then
        Product saved = productRepository.findById(id).orElseThrow();
        assertThat(saved.getActive()).isFalse();
        assertThat(saved.getStockQuantity()).isEqualTo(6);
    }

    @Test
    void changeStock_addsOrTakesUnits_butNeverBelowZero() {
        // Given
        Long id = saveProductWithStock(10);

        // When + Then: 10 + 5 - 3 = 12
        productService.changeStock(id, 5);
        assertThat(productService.changeStock(id, -3).orElseThrow().getStockQuantity()).isEqualTo(12);

        // ...and taking 13 from 12 is refused
        assertThatThrownBy(() -> productService.changeStock(id, -13)).isInstanceOf(InsufficientStockException.class);
        assertThat(productRepository.findById(id).orElseThrow().getStockQuantity()).isEqualTo(12);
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
