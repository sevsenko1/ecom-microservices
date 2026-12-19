package com.ecommerce.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Starts the whole service, to prove that its beans and settings fit together. */
@SpringBootTest(properties = {
		// The real settings, read from the repo instead of a running config server
		"spring.config.additional-location=file:../configserver/src/main/resources/config/gateway-service.yml",
		"spring.cloud.config.enabled=false",
		"eureka.client.enabled=false"
})
class GatewayApplicationTests {

	@Test
	void contextLoads() {
	}

}
