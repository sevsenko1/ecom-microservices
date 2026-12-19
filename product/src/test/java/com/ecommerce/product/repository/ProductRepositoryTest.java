package com.ecommerce.product.repository;

import com.ecommerce.product.model.Product;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the real SQL on a real PostgreSQL container. Docker must be running. */
@Testcontainers
@DataJpaTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create"
})
class ProductRepositoryTest {

    // Started before the tests and removed after them; @ServiceConnection gives Spring its address and password.
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:14");

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void decreaseStock_enoughStock_takesTheQuantity() {
        // Given
        Long id = saveProduct(5, true);

        // When
        int updatedRows = productRepository.decreaseStock(id, 3);

        // Then
        assertThat(updatedRows).isEqualTo(1);
        assertThat(stockInDatabase(id)).isEqualTo(2);
    }

    @Test
    void decreaseStock_notEnoughStock_changesNothing() {
        // Given
        Long id = saveProduct(2, true);

        // When
        int updatedRows = productRepository.decreaseStock(id, 3);

        // Then
        assertThat(updatedRows).isZero();
        assertThat(stockInDatabase(id)).isEqualTo(2);
    }

    @Test
    void decreaseStock_inactiveProduct_changesNothing() {
        // Given
        Long id = saveProduct(5, false);

        // When
        int updatedRows = productRepository.decreaseStock(id, 3);

        // Then
        assertThat(updatedRows).isZero();
        assertThat(stockInDatabase(id)).isEqualTo(5);
    }

    private Long saveProduct(int stock, boolean active) {
        Product product = new Product();
        product.setName("Keyboard");
        product.setPrice(new BigDecimal("10.50"));
        product.setStockQuantity(stock);
        product.setActive(active);
        return productRepository.saveAndFlush(product).getId();
    }

    private Integer stockInDatabase(Long id) {
        // Forget the copy in memory, so the value is read from PostgreSQL again.
        entityManager.clear();
        return productRepository.findById(id).orElseThrow().getStockQuantity();
    }
}
