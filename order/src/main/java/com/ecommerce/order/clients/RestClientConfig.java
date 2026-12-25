package com.ecommerce.order.clients;

import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

import java.io.IOException;

@Configuration
public class RestClientConfig {

    @Autowired(required = false)
    private ObservationRegistry observationRegistry;

    @Autowired(required = false)
    private Tracer tracer;

    @Autowired(required = false)
    private Propagator propagator;

    @Bean
    @LoadBalanced
    public RestClient.Builder restClientBuilder(ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder,
                                                HttpClientSettings settings){
        // The settings carry the timeouts from spring.http.clients; a plain builder() would ignore them.
        RestClient.Builder builder=RestClient.builder()
                .requestFactory(requestFactoryBuilder.build(settings))
                .requestInterceptor(reportMissingInstanceAsUnavailable());

        if(observationRegistry!= null){
            builder.requestInterceptor(createTracingInterceptor());
        }
        return builder;
    }

    /**
     * The load balancer throws IllegalStateException when Eureka knows no instance of a service.
     * As an IOException it reaches callers as ResourceAccessException, like a refused connection.
     */
    private ClientHttpRequestInterceptor reportMissingInstanceAsUnavailable() {
        return (request, body, execution) -> {
            try {
                return execution.execute(request, body);
            } catch (IllegalStateException e) {
                throw new IOException(e.getMessage(), e);
            }
        };
    }

    private ClientHttpRequestInterceptor createTracingInterceptor() {
        return ((request, body, execution) -> {
            if (tracer != null && propagator != null
                    && tracer.currentSpan() != null) {
                propagator.inject(tracer.currentTraceContext().context(),
                        request.getHeaders(),
                        ((carrier, key, value) -> carrier.add(key,value)));
            }
            return execution.execute(request, body);
        }
        );
    }
}
