package com.example.health.controller;

import com.example.health.model.User;
import com.example.health.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ProfileController {
    private final UserRepository users;
    private final PasswordEncoder encoder;

    public ProfileController(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    public record Registration(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_]{3,64}") String username,
                               @NotBlank @Email @Size(max = 255) String email,
                               @NotBlank @Size(min = 12, max = 72) String password) {}
    public record Update(@NotBlank @Size(max = 255) String firstName,
                         @NotBlank @Size(max = 255) String lastName,
                         @Size(max = 255) String phone) {}
    public record Profile(Long id, String username, String email, String firstName, String lastName, String phone) {
        static Profile of(User user) {
            return new Profile(user.getId(), user.getUsername(), user.getEmail(), user.getFirstName(),
                    user.getLastName(), user.getPhone());
        }
    }

    @GetMapping("/auth/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @PostMapping("/auth/register")
    public ResponseEntity<Map<String, Long>> register(@Valid @RequestBody Registration input) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.badRequest().build();
        }
        User user = new User();
        user.setUsername(input.username());
        user.setEmail(input.email());
        user.setPasswordHash(encoder.encode(input.password()));
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException duplicate) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        log("user_created", user);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", user.getId()));
    }

    private User owner(Principal principal, Long requested) {
        Long authenticated = Long.valueOf(principal.getName());
        if (requested != null && !authenticated.equals(requested)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return users.findById(authenticated)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    @GetMapping({"/profile", "/profile/{id}"})
    public Profile read(Principal principal, @PathVariable(required = false) Long id) {
        User user = owner(principal, id);
        log("user_read", user);
        return Profile.of(user);
    }

    @PutMapping({"/profile", "/profile/{id}"})
    public Profile update(Principal principal, @PathVariable(required = false) Long id,
                          @Valid @RequestBody Update input) {
        User user = owner(principal, id);
        user.setFirstName(input.firstName());
        user.setLastName(input.lastName());
        user.setPhone(input.phone());
        users.saveAndFlush(user);
        log("user_updated", user);
        return Profile.of(user);
    }

    private void log(String event, User user) {
        LoggerFactory.getLogger(ProfileController.class).atInfo().addKeyValue("event", event)
                .addKeyValue("user_id", user.getId()).log(event);
    }
}
