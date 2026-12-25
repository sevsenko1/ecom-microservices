package com.ecommerce.product.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.OAuthFlow;
import io.swagger.v3.oas.annotations.security.OAuthFlows;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/** Describes this API for Swagger UI. The gateway shows it, so requests go to the gateway ("/") too. */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "Products", version = "1", description = "Browsing needs a signed-in customer; changing products needs the PRODUCT role."),
        servers = @Server(url = "/"),
        security = {@SecurityRequirement(name = "keycloak"), @SecurityRequirement(name = "token")})
@SecurityScheme(name = "keycloak", type = SecuritySchemeType.OAUTH2, description = "Sign in with Keycloak",
        flows = @OAuthFlows(authorizationCode = @OAuthFlow(
                authorizationUrl = "${KEYCLOAK_ISSUER_URI:http://localhost:8443/realms/ecom-app}/protocol/openid-connect/auth",
                tokenUrl = "${KEYCLOAK_ISSUER_URI:http://localhost:8443/realms/ecom-app}/protocol/openid-connect/token")))
@SecurityScheme(name = "token", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "Or paste an access token")
public class OpenApiConfig {
}
