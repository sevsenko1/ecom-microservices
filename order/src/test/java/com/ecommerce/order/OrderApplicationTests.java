package com.ecommerce.order;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.clients.UserServiceClient;
import com.ecommerce.order.dto.CartItemRequest;
import com.ecommerce.order.service.CartService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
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
		"resilience4j.retry.instances.retryBreaker.waitDuration=10ms"
})
class OrderApplicationTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:14");

	// Accepts connections but never answers, like a service that hangs
	private static ServerSocket hangingService;

	@DynamicPropertySource
	static void userServiceHangs(DynamicPropertyRegistry registry) throws IOException {
		hangingService = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
		registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri",
				() -> "http://127.0.0.1:" + hangingService.getLocalPort());
	}

	@AfterAll
	static void stopHangingService() throws IOException {
		hangingService.close();
	}

	@MockitoBean
	private ProductServiceClient productServiceClient;

	@Autowired
	private UserServiceClient userServiceClient;

	@Autowired
	private CartService cartService;

	@Autowired
	private RestClient.Builder restClientBuilder;

	@Test
	void contextLoads() {
	}

	@Test
	void addToCart_productServiceDown_triesThreeTimesThenGivesUp() {
		// Given
		when(productServiceClient.getProductDetails("1")).thenThrow(new ResourceAccessException("product-service is down"));

		// When + Then: @Retry only works through Spring's proxy, so a unit test cannot show this
		assertThatThrownBy(() -> cartService.addToCart("keycloak-user-1", oneOf("1")))
				.isInstanceOf(ResourceAccessException.class);
		verify(productServiceClient, times(3)).getProductDetails("1");
	}

	@Test
	void addToCart_errorThatWillNotPass_isNotRetried() {
		// Given
		when(productServiceClient.getProductDetails("1")).thenThrow(new IllegalArgumentException("a bug"));

		// When + Then
		assertThatThrownBy(() -> cartService.addToCart("keycloak-user-1", oneOf("1")))
				.isInstanceOf(IllegalArgumentException.class);
		verify(productServiceClient, times(1)).getProductDetails("1");
	}

	@Test
	void serviceNotRegisteredInEureka_countsAsUnavailable() {
		// Given: a service that Eureka does not know, e.g. because it was shut down
		RestClient client = restClientBuilder.clone().baseUrl("http://no-such-service").build();

		// When + Then: the same exception as for a service that refuses the connection
		assertThatThrownBy(() -> client.get().uri("/").retrieve().toBodilessEntity())
				.isInstanceOf(ResourceAccessException.class);
	}

	private static CartItemRequest oneOf(String productId) {
		CartItemRequest request = new CartItemRequest();
		request.setProductId(productId);
		request.setQuantity(1);
		return request;
	}

	@Test
	void serviceHangs_callGivesUpInsteadOfWaitingForever() {
		// Takes about 5 seconds: it waits for the real read-timeout from order-service.yml.
		// product-service is called through the same RestClient builder.
		assertTimeoutPreemptively(Duration.ofSeconds(15), () ->
				assertThatThrownBy(() -> userServiceClient.getUserDetails("keycloak-user-1"))
						.isInstanceOf(ResourceAccessException.class));
	}

}
