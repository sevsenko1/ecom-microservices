package com.ecommerce.notification;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;

/** Starts the whole service, to prove that its beans and settings fit together. */
@SpringBootTest
// An in-memory stand-in for Kafka; with the real binder the test waits a minute for a broker.
@Import(TestChannelBinderConfiguration.class)
class NotificationApplicationTests {

	@Test
	void contextLoads() {
	}

}
