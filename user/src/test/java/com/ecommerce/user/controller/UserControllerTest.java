package com.ecommerce.user.controller;

import com.ecommerce.user.dto.UserRequest;
import com.ecommerce.user.dto.UserResponse;
import com.ecommerce.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web layer tests for {@link UserController}. UserService is a mock: no MongoDB, no Keycloak, no config server.
 */
@WebMvcTest(controllers = UserController.class,
        properties = {"spring.cloud.config.enabled=false", "eureka.client.enabled=false"})
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void createUser_validRequest_registersTheUser() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration("ayse@example.com")))
                .andExpect(status().isOk());

        verify(userService).addUser(any(UserRequest.class));
    }

    @Test
    void createUser_keycloakDown_returns503() throws Exception {
        // Given
        doThrow(new ResourceAccessException("connection refused")).when(userService).addUser(any());

        // When / Then
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration("ayse@example.com")))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void createUser_blankFields_returns400AndNamesEachField() throws Exception {
        // When / Then: nothing reaches the service, so no Keycloak account is created
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userName": " ", "password": "", "email": ""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.userName").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.email").exists());

        verify(userService, never()).addUser(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cat", "cat@email", "cat@email.coö", "cat @email.com"})
    void createUser_malformedEmail_returns400(String email) throws Exception {
        // When / Then
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(email)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        verify(userService, never()).addUser(any());
    }

    @Test
    void getMe_returnsTheUserFromTheHeader() throws Exception {
        // Given
        UserResponse ayse = new UserResponse();
        ayse.setFirstName("Ayse");
        when(userService.fetchUserByKeycloakId("kc-ayse")).thenReturn(Optional.of(ayse));

        // When / Then
        mockMvc.perform(get("/api/users/me").header( "X-User-ID" , "kc-ayse"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Ayse"));
    }

    @Test
    void updateMe_updatesTheUserFromTheHeader() throws Exception {
        // Given
        when(userService.updateUserByKeycloakId(eq("kc-ayse"), any(UserRequest.class))).thenReturn(true);

        // When / Then
        mockMvc.perform(put("/api/users/me").header("X-User-ID", "kc-ayse")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone": "5550000000"}
                                """))
                .andExpect(status().isOk());

        // ...and "me" was not taken for an id
        verify(userService, never()).updateUser(any(), any());
    }

    @Test
    void updateUser_onlyThePhone_isAccepted() throws Exception {
        // Given
        when(userService.updateUser(eq("1"), any(UserRequest.class))).thenReturn(true);

        // When / Then: user name, password and email are only required at registration
        mockMvc.perform(put("/api/users/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone": "5550000000"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void updateUser_malformedEmail_returns400() throws Exception {
        // When / Then
        mockMvc.perform(put("/api/users/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "cat@email"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        verify(userService, never()).updateUser(any(), any());
    }

    private static String registration(String email) {
        return """
                {"userName": "ayse", "password": "test-password", "email": "%s"}
                """.formatted(email);
    }
}
