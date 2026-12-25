package com.ecommerce.gateway;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

@Configuration
public class GatewayConfig {

    @Bean
    public RedisRateLimiter redisRateLimiter(){
        // 10 requests a second per caller, with bursts up to 20. One a second refused normal browsing (429).
        return new RedisRateLimiter(10,20,1);
    }

    @Bean
    public KeyResolver hostKeyResolver(){
        return exchange -> Mono.just(exchange.getRequest().getRemoteAddress().getHostName());
    }

    @Bean
    public RouteLocator customRouteLocator(RouteLocatorBuilder builder){
        return builder.routes()
                .route("product-service", r -> r
                        .path("/api/products/**")
                        .filters(f -> f.retry(retryConfig -> retryConfig
                                        .setRetries(10)
                                        .setMethods(HttpMethod.GET)
                                )
                                .requestRateLimiter(config -> config
                                        .setRateLimiter(redisRateLimiter())
                                        .setKeyResolver(hostKeyResolver()))
                                .circuitBreaker(config ->
                                config.setName("ecomBreaker")
                                        .setFallbackUri("forward:/fallback/products")))

                        .uri("lb://PRODUCT-SERVICE"))
                .route("user-service", r -> r
                        .path("/api/users/**")
                        .uri("lb://USER-SERVICE"))
                .route("order-service", r -> r
                        .path("/api/orders/**","/api/cart/**")
                        .uri("lb://ORDER-SERVICE"))
                // The API descriptions that Swagger UI shows (springdoc.swagger-ui.urls)
                .route("product-docs", r -> r.path("/docs/product")
                        .filters(f -> f.setPath("/v3/api-docs")).uri("lb://PRODUCT-SERVICE"))
                .route("user-docs", r -> r.path("/docs/user")
                        .filters(f -> f.setPath("/v3/api-docs")).uri("lb://USER-SERVICE"))
                .route("order-docs", r -> r.path("/docs/order")
                        .filters(f -> f.setPath("/v3/api-docs")).uri("lb://ORDER-SERVICE"))
                .build();
    }
}
