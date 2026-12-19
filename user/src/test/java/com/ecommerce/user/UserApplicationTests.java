package com.ecommerce.user;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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

	@Test
	void contextLoads() {
	}

}
