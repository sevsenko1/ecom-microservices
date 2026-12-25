package com.ecommerce.user.controller;

import com.ecommerce.user.dto.UserRequest;
import com.ecommerce.user.dto.UserResponse;
import com.ecommerce.user.service.UserService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;




@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
@Slf4j
public class UserController {

    private final UserService userService;

    @Hidden // closed at the gateway, like every other hidden method here
    @GetMapping()
    public ResponseEntity<List<UserResponse>> getAllUsers() {
        return new ResponseEntity<>(userService.fetchAllUsers(), HttpStatus.OK);
    }

    /** The caller's own profile. The gateway sets X-User-ID from the token, so nobody can ask for someone else's. */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> getMe(@Parameter(hidden = true) @RequestHeader("X-User-ID") String keycloakId) {
        return userService.fetchUserByKeycloakId(keycloakId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/me")
    public ResponseEntity<String> updateMe(@Parameter(hidden = true) @RequestHeader("X-User-ID") String keycloakId,
                                           @Valid @RequestBody UserRequest updatedUserRequest) {
        if (userService.updateUserByKeycloakId(keycloakId, updatedUserRequest))
            return ResponseEntity.ok("user updated successfully!");
        return ResponseEntity.notFound().build();
    }

    @Hidden
    @GetMapping("/{id}")
    public ResponseEntity<UserResponse> getUser(@PathVariable String id) {
        log.info("Request received for user: {}", id);
        return userService.fetchUser(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @Hidden
    @GetMapping("/keycloak/{keycloakId}")
    public ResponseEntity<UserResponse> getUserByKeycloakId(@PathVariable String keycloakId) {
        return userService.fetchUserByKeycloakId(keycloakId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @SecurityRequirements // none: registration is public
    @PostMapping()
    public ResponseEntity<String> createUser(@Validated(UserRequest.OnCreate.class) @RequestBody UserRequest userRequest) {
        userService.addUser(userRequest);
        return ResponseEntity.ok("user added successfully!");
    }

    @Hidden
    @PutMapping("/{id}")
    public ResponseEntity<String> updateUser(@PathVariable String id, @Valid @RequestBody UserRequest updatedUserRequest) {
        boolean updated = userService.updateUser(id, updatedUserRequest);
        if (updated)
            return ResponseEntity.ok("user updated successfully!");
        return ResponseEntity.notFound().build();
    }

    /** The unique index refused the email: an update to a taken one, or two registrations at the same moment. */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<String> handleDuplicateEmail() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body("Email is already registered");
    }
}
