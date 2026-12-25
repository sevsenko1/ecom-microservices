package com.ecommerce.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/** Starts the whole gateway with its real routes, to check what it does and does not forward. */
@SpringBootTest(properties = {
        "spring.config.additional-location=file:../configserver/src/main/resources/config/gateway-service.yml",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
@AutoConfigureWebTestClient
class GatewayRoutesTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void customer_cannotReachEureka() {
        // Given: a signed-in customer
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority( "ROLE_USER" )))
                // When
                .get().uri("/eureka/apps")
                .exchange()
                // Then
                .expectStatus().isNotFound();
    }

    @Test
    void visitorWithoutAToken_canOpenSwaggerUi() {
        webTestClient.get().uri("/swagger-ui.html")
                .exchange()
                .expectStatus().is3xxRedirection();

        // The page asks this address which API descriptions to show
        webTestClient.get().uri("/v3/api-docs/swagger-config")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.urls.length()").isEqualTo(3);
    }
}
