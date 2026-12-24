package com.ecommerce.order.repository;

import com.ecommerce.order.model.Order;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Integration tests for {@link OrderRepository}, on a real PostgreSQL container. */
@Testcontainers
@DataJpaTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create"
})
class OrderRepositoryTest {

    private static final String AYSE = "kc-ayse";
    private static final String MEHMET = "kc-mehmet";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:14");

    @Autowired
    private OrderRepository orderRepository;

    @Test
    void findByUserId_twoCustomers_returnsOnlyTheCallersOrders() {
        // Given
        saveOrder(AYSE, "10.00");
        saveOrder(MEHMET, "20.00");

        // When
        List<Order> orders = orderRepository.findByUserIdOrderByIdDesc(AYSE);

        // Then
        assertThat(orders).hasSize(1);
        assertThat(orders.get(0).getUserId()).isEqualTo(AYSE);
    }

    @Test
    void findByUserId_twoOrders_newestFirst() {
        // Given
        Long older = saveOrder(AYSE, "10.00");
        Long newer = saveOrder(AYSE, "20.00");

        // When
        List<Order> orders = orderRepository.findByUserIdOrderByIdDesc(AYSE);

        // Then
        assertThat(orders).extracting(Order::getId).containsExactly(newer, older);
    }

    private Long saveOrder(String userId, String total) {
        Order order = new Order();
        order.setUserId(userId);
        order.setTotalAmount(new BigDecimal(total));
        return orderRepository.saveAndFlush(order).getId();
    }
}
