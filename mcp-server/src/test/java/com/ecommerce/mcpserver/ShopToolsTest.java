package com.ecommerce.mcpserver;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ShopToolsTest {

    private MockRestServiceServer gateway; // plays the gateway, nothing real is called
    private ShopTools shopTools;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        gateway = MockRestServiceServer.bindTo(builder).build();
        shopTools = new ShopTools(new ShopClient(builder, "http://gateway"));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void searchProducts_returnsWhatTheGatewayFound() {
        // Given
        gateway.expect(requestTo("http://gateway/api/products/search?keyword=keyboard"))
                .andRespond(withSuccess("""
                        [{"id": 7, "name": "Mechanical keyboard", "price": 850.00, "stockQuantity": 3}]
                        """, MediaType.APPLICATION_JSON));

        // When
        List<Product> products = shopTools.searchProducts("keyboard");

        // Then
        assertThat(products).hasSize(1);
        assertThat(products.getFirst().name()).isEqualTo("Mechanical keyboard");
    }

    @Test
    void getProduct_unknownId_tellsTheAssistantWhichIdIsMissing() {
        // Given
        gateway.expect(requestTo("http://gateway/api/products/99"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        // When + Then
        assertThatThrownBy(() -> shopTools.getProduct(99))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("99");
    }

    @Test
    void searchProducts_sendsTheCallersTokenToTheGateway() {
        // Given
        signInWithToken("customer-token");
        gateway.expect(requestTo("http://gateway/api/products/search?keyword=mouse"))
                .andExpect(header("Authorization", "Bearer customer-token"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        // When
        shopTools.searchProducts("mouse");

        // Then
        gateway.verify();
    }

    private void signInWithToken(String token) {
        Jwt jwt = Jwt.withTokenValue(token).header("alg", "none").subject("kc-123").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
