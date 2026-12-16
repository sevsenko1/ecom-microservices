package com.ecommerce.order.clients;


import com.ecommerce.order.dto.UserResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange
public interface UserServiceClient {

    /** The order service identifies users by their Keycloak id (the JWT subject). */
    @GetExchange("/api/users/keycloak/{keycloakId}")
    UserResponse getUserDetails(@PathVariable String keycloakId);
}
