package com.ecommerce.gateway;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

@Configuration
public class GatewayConfig {

    @Value("${EUREKA_SERVER_URL:http://localhost:8761}")
    private String eurekaServerUrl;

    @Bean
    public RedisRateLimiter redisRateLimiter(){// 1 request per sec rn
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

//                        .filters(f->f.rewritePath("/products(?<segment>/?.*)",
//                                "/api/products${segment}"))
                        .uri("lb://PRODUCT-SERVICE"))
                .route("user-service", r -> r
                        .path("/api/users/**")
//                        .filters(f->f.rewritePath("/users(?<segment>/?.*)",
//                                "/api/users${segment}"))
                        .uri("lb://USER-SERVICE"))
                .route("order-service", r -> r
                        .path("/api/orders/**","/api/cart/**")
//                        .filters(f->f.rewritePath("/orders(?<segment>.*)",
//                                "/api/${segment}"))
                        .uri("lb://ORDER-SERVICE"))
                .route("eureka-server", r -> r
                        .path("/eureka/main")
                        .filters(f->f.rewritePath("/eureka/main","/"))
                        .uri(eurekaServerUrl))
                .route("eureka-server-static", r -> r
                        .path("/eureka/**")
                        .uri(eurekaServerUrl))
                .build();
    }
}
