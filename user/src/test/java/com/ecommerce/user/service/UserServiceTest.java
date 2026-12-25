package com.ecommerce.user.service;

import com.ecommerce.user.dto.UserRequest;
import com.ecommerce.user.dto.UserResponse;
import com.ecommerce.user.model.User;
import com.ecommerce.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UserService}. MongoDB and the Keycloak Admin API are mocks.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String KEYCLOAK_ID = "kc-123";

    @Mock
    private UserRepository userRepository;
    @Mock
    private KeyCloakAdminService keyCloakAdminService;

    @InjectMocks
    private UserService userService;

    @Test
    void addUser_createsTheKeycloakAccountFirst_thenSavesTheUserWithItsKeycloakId() {
        // Given: Keycloak hands out an admin token and creates the account with id kc-123
        UserRequest request = new UserRequest();
        request.setUserName("ayse");
        request.setFirstName("Ayse");
        request.setEmail("ayse@example.com");
        when(keyCloakAdminService.getAdminAccessToken()).thenReturn("admin-token");
        when(keyCloakAdminService.createUser("admin-token", request)).thenReturn(KEYCLOAK_ID);

        // When
        userService.addUser(request);

        // Then: Keycloak first, MongoDB last
        InOrder order = inOrder(keyCloakAdminService, userRepository);
        order.verify(keyCloakAdminService).createUser("admin-token", request);
        order.verify(userRepository).save(any(User.class));

        // ...and the saved user carries the Keycloak id. Without it the gateway's
        // X-User-ID could never be matched to this user, and they could not order.
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getKeycloakId()).isEqualTo(KEYCLOAK_ID);
        assertThat(saved.getValue().getEmail()).isEqualTo("ayse@example.com");
    }

    @Test
    void updateUserByKeycloakId_changesTheGivenFieldAndKeepsTheRest() {
        // Given
        User ayse = user(KEYCLOAK_ID, "Ayse");
        when(userRepository.findByKeycloakId(KEYCLOAK_ID)).thenReturn(Optional.of(ayse));
        UserRequest request = new UserRequest();
        request.setPhone("5550000000");

        // When
        boolean updated = userService.updateUserByKeycloakId(KEYCLOAK_ID, request);

        // Then
        assertThat(updated).isTrue();
        verify(userRepository).save(ayse);
        assertThat(ayse.getPhone()).isEqualTo("5550000000");
        assertThat(ayse.getFirstName()).isEqualTo("Ayse");
    }

    @Test
    void fetchUserByKeycloakId_knownId_returnsTheUser() {
        // Given
        when(userRepository.findByKeycloakId(KEYCLOAK_ID)).thenReturn(Optional.of(user(KEYCLOAK_ID,"Ayse")) );

        // When
        Optional<UserResponse> result = userService.fetchUserByKeycloakId(KEYCLOAK_ID);

        // Then
        assertThat(result).isPresent();
        assertThat(result.get().getFirstName()).isEqualTo( "Ayse");
    }

    @Test
    void fetchUserByKeycloakId_unknownId_returnsEmpty() {
        // Given
        when(userRepository.findByKeycloakId("kc-999")).thenReturn( Optional.empty() );

        // When
        Optional<UserResponse> result = userService.fetchUserByKeycloakId("kc-999");

        // Then
        assertThat(result).isEmpty() ;
    }

    @Test
    void updateUser_unknownUser_returnsFalseAndSavesNothing() {
        // Given
        when(userRepository.findById("yok-123")).thenReturn(Optional.empty());

        // When
        boolean updated = userService.updateUser("yok-123", new UserRequest());

        // Then
        assertThat(updated).isFalse() ;
        verify(userRepository, never()).save( any());
    }
    // ---- helpers ----

    private static User user(String keycloakId, String firstName) {
        User user = new User();
        user.setId("mongo-1");
        user.setKeycloakId(keycloakId);
        user.setFirstName(firstName);
        return user;
    }

    @Test
    void addUser_emailAlreadyRegistered_returns409AndNeverCallsKeycloak() {
        // Given
        UserRequest request = new UserRequest();
        request.setEmail("ayse@example.com");
        when(userRepository.existsByEmail("ayse@example.com")).thenReturn(true);

        // When + Then
        assertThatThrownBy(() -> userService.addUser(request) )
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining( "409");
        verify(keyCloakAdminService, never()).createUser(any(), any());
    }

    @Test
    void addUser_undoFailsToo_stillReportsTheFirstError() {
        // Given: MongoDB is down, and Keycloak refuses to delete the account
        when(keyCloakAdminService.getAdminAccessToken()).thenReturn("admin-token");
        when(keyCloakAdminService.createUser(any(), any())).thenReturn(KEYCLOAK_ID);
        when(userRepository.save(any())).thenThrow(new IllegalStateException("mongo is down"));
        doThrow(new IllegalStateException("keycloak is down")).when(keyCloakAdminService).deleteUser(any(), any());

        // When + Then
        assertThatThrownBy(() -> userService.addUser(new UserRequest()))
                .hasMessage("mongo is down");
    }

    @Test
    void addUser_profileCannotBeSaved_deletesTheKeycloakAccount() {
        // Given
        when(keyCloakAdminService.getAdminAccessToken()).thenReturn("admin-token");
        when(keyCloakAdminService.createUser(any(), any())).thenReturn( KEYCLOAK_ID);
        when(userRepository.save(any())).thenThrow (new IllegalStateException("mongo is down"));

        // When + Then
        assertThatThrownBy(() -> userService.addUser(new UserRequest()))
                .hasMessage( "mongo is down" );
        verify(keyCloakAdminService).deleteUser("admin-token", KEYCLOAK_ID );
    }

    @Test
    void addUser_everythingWorks_keepsTheKeycloakAccount() {
        // Given
        when(keyCloakAdminService.getAdminAccessToken()).thenReturn("admin-token");
        when(keyCloakAdminService.createUser(any(), any())).thenReturn(KEYCLOAK_ID);

        // When
        userService.addUser (new UserRequest());

        // Then
        verify(userRepository).save(any());
        verify(keyCloakAdminService, never() ).deleteUser(any(), any());
    }
}
