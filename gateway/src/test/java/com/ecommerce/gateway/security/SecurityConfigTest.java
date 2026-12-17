package com.ecommerce.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/**
 * Tests the gateway's access rules in {@link SecurityConfig}. No gateway routes, Keycloak or services
 * start: a small stand-in controller answers 200 behind the security rules, so the status code shows
 * only whether security let the request through (200), asked for a login (401) or refused it (403).
 */
@WebFluxTest(controllers = SecurityConfigTest.StandInController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
@Import({SecurityConfig.class, SecurityConfigTest.StandInController.class})
class SecurityConfigTest {

    @Autowired
    private WebTestClient webTestClient;

    // The real decoder would fetch Keycloak's keys; mockJwt() below skips decoding altogether
    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @Test
    void noToken_ordersAreRefusedWith401() {
        webTestClient.get().uri("/api/orders")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void noToken_healthIsOpen() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void userRole_canBrowseProducts() {
        // mockJwt(): pretend a valid token with this role was sent
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .get().uri("/api/products")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void productRole_canCreateProducts() {
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_PRODUCT")))
                .post().uri("/api/products")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void userRole_cannotCreateProducts() {
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority( "ROLE_USER" )))
                . post().uri( "/api/products" )
                .exchange()
                .expectStatus().isForbidden();
    }

    /** Stands in for the services behind the gateway: every allowed request gets 200. */
    @RestController
    static class StandInController {
        @GetMapping({"/api/orders", "/api/products", "/actuator/health", "/api/users"})
        String get() {
            return "ok";
        }

        @PostMapping({"/api/products", "/api/orders"})
        String post() {
            return "ok";
        }
    }
}
