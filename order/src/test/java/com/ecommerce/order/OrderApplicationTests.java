package com.ecommerce.order;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.service.CartService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Starts the whole service, to prove that its beans and settings fit together. Docker must be running. */
@Testcontainers
@SpringBootTest(properties = {
		// The real settings, read from the repo instead of a running config server
		"spring.config.additional-location=file:../configserver/src/main/resources/config/order-service.yml",
		"spring.cloud.config.enabled=false",
		"eureka.client.enabled=false",
		"spring.cloud.bus.enabled=false",
		"resilience4j.retry.instances.retryBreaker.waitDuration=10ms"
})
class OrderApplicationTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:14");

	@MockitoBean
	private ProductServiceClient productServiceClient;

	@Autowired
	private CartService cartService;

	@Test
	void contextLoads() {
	}

	@Test
	void addToCart_productServiceDown_triesFiveTimesThenGivesUp() {
		// Given
		when(productServiceClient.getProductDetails("1")).thenThrow(new RuntimeException("product-service is down"));
		CartItemRequest request = new CartItemRequest();
		request.setProductId("1");
		request.setQuantity(1);

		// When
		boolean added = cartService.addToCart("keycloak-user-1", request);

		// Then: @Retry only works through Spring's proxy, so a unit test cannot show this
		assertThat(added).isFalse();
		verify(productServiceClient, times(5)).getProductDetails("1");
	}

}
