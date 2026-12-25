package com.ecommerce.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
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

    // The real decoder would fetch Keycloak's keys; mockJwt() skips decoding (and reading the roles) altogether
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
                . post().uri("/api/products")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void tokenWithoutRoles_isRefusedWith403() {
        // Given
        Jwt token = Jwt.withTokenValue("token").header("alg", "none").subject("user-1").build();
        when(jwtDecoder.decode("token")).thenReturn(Mono.just(  token));

        // When + Then
        webTestClient.get().uri("/api/products")
                .headers(headers -> headers.setBearerAuth("token"))
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void tokenWithUserRole_canBrowseProducts() {
        // Given
        Jwt token = Jwt.withTokenValue("token").header("alg", "none").subject("user-1")
                .claim("resource_access", Map.of("oauth2-pkce", Map.of("roles", List.of("USER" ))))
                .build();
        when(jwtDecoder.decode("token")).thenReturn(Mono.just(token));

        // When + Then
        webTestClient.get().uri("/api/products")
                .headers(headers -> headers.setBearerAuth("token"))
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void userRole_canReadOwnProfile() {
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .get().uri("/api/users/me")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void userRole_cannotListAllUsers() {
        webTestClient.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .get().uri("/api/users")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void noToken_canRegister() {
        webTestClient.post ().uri("/api/users")
                .exchange()
                .expectStatus().isOk ();
    }

    @Test
    void noToken_cannotListAllUsers() {
        webTestClient.get().uri( "/api/users" )
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /** Stands in for the services behind the gateway: every allowed request gets 200. */
    @RestController
    static class StandInController {
        @GetMapping({"/api/orders", "/api/products", "/actuator/health", "/api/users", "/api/users/me"})
        String get() {
            return "ok";
        }

        @PostMapping({"/api/products", "/api/orders", "/api/users"})
        String post() {
            return "ok";
        }
    }
}
