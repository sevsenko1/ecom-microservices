package com.ecommerce.gateway;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.reactive.server.WebTestClient;

/** The gateway forwards here when product-service is down, with the method of the original request. */
class FallBackControllerTest {

    private final WebTestClient webTestClient = WebTestClient.bindToController(new FallBackController()).build();

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST", "PUT", "PATCH", "DELETE"})
    void productServiceDown_everyMethodGets503(String method) {
        webTestClient.method(HttpMethod.valueOf(method)).uri("/fallback/products")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
