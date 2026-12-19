package com.ecommerce.user.repository;

import com.ecommerce.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DuplicateKeyException;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real query on a real MongoDB container. Docker must be running. */
@Testcontainers
@DataMongoTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false"
})
class UserRepositoryTest {

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongodb/mongodb-community-server:latest");

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void clearUsers() {
        // Unlike @DataJpaTest, @DataMongoTest does not undo what a test saved.
        userRepository.deleteAll();
    }

    @Test
    void findByKeycloakId_twoUsers_returnsTheRightOne() {
        // Given
        saveUser("ayse@example.com", "kc-1");
        saveUser("fakeayse@email.com", "fake");

        // When
        Optional<User> result = userRepository.findByKeycloakId("fake");

        // Then
        assertThat(result).isPresent();
        assertThat(result.get().getEmail()).isEqualTo("fakeayse@email.com");
    }

    @Test
    void findByKeycloakId_unknownId_returnsEmpty() {
        // Given
        saveUser("ayse@example.com", "kc-1");

        // When
        Optional<User> result = userRepository.findByKeycloakId( "fake");

        // Then
        assertThat(result).isEmpty() ;
    }

    @Test
    void save_emailAlreadyTaken_isRefused() {
        // Given
        saveUser("ayse@example.com", "kc-1");

        // When + Then
        assertThatThrownBy(() -> saveUser( "ayse@example.com" , "kc-2"))
                .isInstanceOf( DuplicateKeyException.class);
        assertThat(userRepository.count()).isEqualTo( 1 );
    }

    private void saveUser(String email, String keycloakId) {
        User user = new User();
        user.setEmail(email);
        user.setKeycloakId(keycloakId);
        userRepository.save(user);
    }
}
