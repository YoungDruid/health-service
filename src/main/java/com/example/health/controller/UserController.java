package com.example.health.controller;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.example.health.model.User;
import com.example.health.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/user")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private void success(String event, Long id) {
        log.atInfo().addKeyValue("event", event).addKeyValue("user_id", id).log(event);
    }

    private <T> ResponseEntity<T> missing(Long id) {
        log.atWarn().addKeyValue("event", "user_missing").addKeyValue("user_id", id).log("User not found");
        return ResponseEntity.notFound().build();
    }

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<User> create(@Valid @RequestBody User user) {
        User createdUser = userService.create(user);
        success("user_created", createdUser.getId());
        return ResponseEntity.ok(createdUser);
    }

    @GetMapping("/{id}")
    public ResponseEntity<User> getById(@PathVariable Long id) {
        User user = userService.getById(id);

        if (user == null) {
            return missing(id);
        }

        success("user_read", id);
        return ResponseEntity.ok(user);
    }

    @PutMapping("/{id}")
    public ResponseEntity<User> update(
            @PathVariable Long id,
            @Valid @RequestBody User user) {

        User updatedUser = userService.update(id, user);

        if (updatedUser == null) {
            return missing(id);
        }

        success("user_updated", id);
        return ResponseEntity.ok(updatedUser);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        boolean deleted = userService.delete(id);

        if (!deleted) {
            return missing(id);
        }

        success("user_deleted", id);
        return ResponseEntity.noContent().build();
    }
}