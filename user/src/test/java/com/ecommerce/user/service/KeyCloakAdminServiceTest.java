package com.ecommerce.user.service;

import com.ecommerce.user.dto.UserRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * Checks the HTTP requests that {@link KeyCloakAdminService} sends. No Keycloak runs: a stand-in
 * server gives the answers and fails the test if a request differs from what was expected.
 */
class KeyCloakAdminServiceTest {

    private static final String USERS_URL = "http://keycloak/admin/realms/ecom-app/users";

    private MockRestServiceServer keycloak;
    private KeyCloakAdminService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        keycloak = MockRestServiceServer.bindTo(builder).build();
        service = new KeyCloakAdminService(builder);
        ReflectionTestUtils.setField(service, "keycloakServerUrl", "http://keycloak");
        ReflectionTestUtils.setField(service, "realm", "ecom-app");
    }

    @Test
    void createUser_returnsTheIdFromTheLocationHeader() {
        // Given
        keycloak.expect(requestTo(USERS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer admin-token"))
                .andRespond(withCreatedEntity(URI.create(USERS_URL + "/kc-123")));

        // When
        String id = service.createUser("admin-token", new UserRequest());

        // Then
        assertThat(id).isEqualTo("kc-123");
    }

    @Test
    void deleteUser_sendsADeleteForThatAccount() {
        // Given
        keycloak.expect(requestTo(USERS_URL + "/kc-123"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("Authorization", "Bearer admin-token" ))
                .andRespond(withNoContent());

        // When
        service.deleteUser("admin-token", "kc-123");

        // Then
        keycloak.verify();
    }

    @Test
    void createUser_nameAlreadyTaken_returns409() {
        // Given
        keycloak.expect(requestTo(USERS_URL))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        // When + Then
        assertThatThrownBy(() -> service.createUser ("admin-token", new UserRequest()))
                .isInstanceOf( ResponseStatusException.class )
                .hasMessageContaining("409");
    }
}
