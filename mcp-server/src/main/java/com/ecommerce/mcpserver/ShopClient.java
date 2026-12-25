package com.ecommerce.mcpserver;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

/**
 * Calls the shop through the gateway with the token of the person using the assistant, so the
 * gateway's own rules decide what they may see.
 */
@Component
public class ShopClient {

    private final RestClient restClient;

    public ShopClient(RestClient.Builder restClientBuilder, @Value("${shop.gateway-url}") String gatewayUrl) {
        this.restClient = restClientBuilder.baseUrl(gatewayUrl).build();
    }

    public List<Product> search(String keyword) {
        return restClient.get()
                .uri("/api/products/search?keyword={keyword}", keyword)
                .headers(this::addCallersToken)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Optional<Product> findById(long id) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/api/products/{id}", id)
                    .headers(this::addCallersToken)
                    .retrieve()
                    .body(Product.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    private void addCallersToken(HttpHeaders headers) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
            headers.setBearerAuth(caller.getToken().getTokenValue());
        }
    }
}
