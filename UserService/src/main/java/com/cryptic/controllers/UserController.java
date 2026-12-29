package com.cryptic.controllers;

import com.cryptic.dto.UserContact;
import com.cryptic.model.Address;
import com.cryptic.model.User;
import com.cryptic.security.AuthenticatedUser;
import com.cryptic.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/users")
public class UserController {

    private static final String SELF_OR_ADMIN = "hasRole('ADMIN') or #id == principal.id()";

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    // "me" endpoints take the id from the verified token, so there is no id to tamper with
    @GetMapping("/me")
    public ResponseEntity<User> getMe(@AuthenticationPrincipal AuthenticatedUser caller) {
        return getUser(caller.id());
    }

    @GetMapping("/me/addresses/default")
    public ResponseEntity<Address> getMyDefaultAddress(
            @AuthenticationPrincipal AuthenticatedUser caller) {
        return getDefaultAddress(caller.id());
    }

    @GetMapping("/{id}/contact")
    @PreAuthorize("hasAnyRole('DRIVER', 'ADMIN')")
    public ResponseEntity<UserContact> getContact(@PathVariable Long id) {
        return userService.findById(id)
                .map(UserContact::of)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}")
    @PreAuthorize(SELF_OR_ADMIN)
    public ResponseEntity<User> getUser(@PathVariable Long id) {
        return userService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/addresses")
    @PreAuthorize(SELF_OR_ADMIN)
    public ResponseEntity<List<Address>> getAddresses(@PathVariable Long id) {
        List<Address> addresses = userService.getAddresses(id);
        if (addresses.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(addresses);
    }

    @GetMapping("/{id}/addresses/default")
    @PreAuthorize(SELF_OR_ADMIN)
    public ResponseEntity<Address> getDefaultAddress(@PathVariable Long id) {
        return userService.getDefaultAddress(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
