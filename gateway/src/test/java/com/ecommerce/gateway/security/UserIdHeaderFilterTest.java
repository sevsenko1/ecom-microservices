package com.ecommerce.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link UserIdHeaderFilter}. No gateway is started: we hand the filter a fake
 * request and a fake "next step", and look at the request the next step receives.
 */
class UserIdHeaderFilterTest {

    private final UserIdHeaderFilter filter = new UserIdHeaderFilter();

    // The "next step" after our filter. It does nothing except remember the request it was given.
    private final AtomicReference<ServerWebExchange> passedOn = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        passedOn.set(exchange);
        return Mono.empty();
    };

    @Test
    void loggedInUser_headerSentByTheClientIsReplacedByTheTokenSubject() {
        // Given: the caller is logged in as kc-123, but claims to be someone else in the header
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/orders").header("X-User-ID", "someone-else"));
        JwtAuthenticationToken login = new JwtAuthenticationToken(jwtFor("kc-123"));

        // When: the filter runs as this logged-in user
        Mono<Void> result = filter.filter(exchange, chain)
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(login));

        // StepVerifier runs the reactive code and waits for it to finish
        StepVerifier.create(result).verifyComplete();

        // Then: the services behind the gateway only see the id from the token
        assertThat(passedOn.get().getRequest().getHeaders().get("X-User-ID"))
                .containsExactly("kc-123");
    }

    @Test
    void noLogin_headerSentByTheClientIsRemoved() {
        // Given
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/products").header("X-User-ID", "someone-else"));

        // When
        Mono<Void> result = filter.filter(exchange, chain);
        StepVerifier.create(result).verifyComplete() ;

        // Then
        assertThat(passedOn.get().getRequest().getHeaders().containsHeader("X-User-ID")).isFalse();
    }

    private static Jwt jwtFor(String subject) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(subject)
                .build();
    }
}
