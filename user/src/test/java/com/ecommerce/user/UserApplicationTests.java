package com.ecommerce.user;

import com.ecommerce.user.service.KeyCloakAdminService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.ResourceAccessException;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Starts the whole service, to prove that its beans and settings fit together. Docker must be running. */
@Testcontainers
@SpringBootTest(properties = {
		// The real settings, read from the repo instead of a running config server
		"spring.config.additional-location=file:../configserver/src/main/resources/config/user-service.yml",
		"spring.cloud.config.enabled=false",
		"eureka.client.enabled=false",
		"spring.cloud.bus.enabled=false",
		"KEYCLOAK_ADMIN_USERNAME=test",
		"KEYCLOAK_ADMIN_PASSWORD=test"
})
class UserApplicationTests {

	@Container
	@ServiceConnection
	static MongoDBContainer mongo = new MongoDBContainer("mongodb/mongodb-community-server:latest");

	// Accepts connections but never answers, like a Keycloak that hangs
	private static ServerSocket hangingKeycloak;

	@DynamicPropertySource
	static void keycloakHangs(DynamicPropertyRegistry registry) throws IOException {
		hangingKeycloak = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
		registry.add("KEYCLOAK_URL", () -> "http://127.0.0.1:" + hangingKeycloak.getLocalPort());
	}

	@AfterAll
	static void stopHangingKeycloak() throws IOException {
		hangingKeycloak.close();
	}

	@Autowired
	private KeyCloakAdminService keyCloakAdminService;

	@Test
	void contextLoads() {
	}

	@Test
	void keycloakHangs_callGivesUpInsteadOfWaitingForever() {
		// Takes about 5 seconds: it waits for the real read-timeout from user-service.yml
		assertTimeoutPreemptively(Duration.ofSeconds(15), () ->
				assertThatThrownBy(() -> keyCloakAdminService.getAdminAccessToken())
						.isInstanceOf(ResourceAccessException.class));
	}

}
