package com.ecommerce.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;


@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http){
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange

                        // Liveness for Docker/monitoring; details stay hidden without a token.
                        .pathMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        // Swagger UI and the API descriptions it shows; the requests it sends still need a token.
                        .pathMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**", "/webjars/**",
                                "/v3/api-docs/swagger-config", "/docs/**").permitAll()
                        // Everyone signed in can browse products; only product managers can change them.
                        .pathMatchers(HttpMethod.GET, "/api/products/**").hasAnyRole("PRODUCT", "USER")
                        .pathMatchers("/api/products/**").hasRole("PRODUCT")
                        .pathMatchers("/api/orders/**", "/api/cart/**").hasAnyRole("ORDER", "USER")
                        // Customers reach only their own profile. Listing users and access by id stay
                        // internal: order-service calls user-service directly, not through the gateway.
                        .pathMatchers("/api/users/me").hasRole("USER")
                        .pathMatchers(HttpMethod.POST, "/api/users").permitAll()
                        .pathMatchers("/api/users/**").denyAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt -> jwt
                                .jwtAuthenticationConverter(grantedAuthoritiesExtractor())))
                .build();
    }

    private Converter<Jwt, Mono<AbstractAuthenticationToken>> grantedAuthoritiesExtractor(){
        ReactiveJwtAuthenticationConverter jwtAuthenticationConverter=
                new ReactiveJwtAuthenticationConverter();
        jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(jwt ->
                Flux.fromIterable(clientRoles(jwt))
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role)));
        return jwtAuthenticationConverter;
    }

    /**
     * Roles sit under resource_access -> oauth2-pkce -> roles. Keycloak leaves these claims out
     * when a user has no roles, so a missing one means "no roles" (403), not an error (500).
     */
    private static List<String> clientRoles(Jwt jwt) {
        if (jwt.getClaims().get("resource_access") instanceof Map<?, ?> clients
                && clients.get("oauth2-pkce") instanceof Map<?, ?> client
                && client.get("roles") instanceof List<?> roles) {
            return roles.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

}
