package com.cryptic.controllers;

import com.cryptic.dto.CompleteProfileRequest;
import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/auth/oauth2")
public class ProfileCompletionController {

    private static final Logger log = LoggerFactory.getLogger(ProfileCompletionController.class);

    private final UserRepository userRepository;
    private final JwtService jwtService;

    public ProfileCompletionController(UserRepository userRepository,
                                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    @PostMapping("/complete-profile")
    public ResponseEntity<?> completeProfile(
            @RequestBody CompleteProfileRequest request) {

        if (request.profileToken() == null) {
            return error(HttpStatus.UNAUTHORIZED, "profileToken is required");
        }
        Optional<String> email = jwtService.extractProfileEmail(request.profileToken());
        if (email.isEmpty()) {
            if (jwtService.isValid(request.profileToken())) {
                // the common mix-up: the login response already contained an access token
                log.info("complete-profile called with an access token instead of a profileToken");
                return error(HttpStatus.UNAUTHORIZED,
                        "This is an access token, not a profileToken. Your profile is already "
                                + "complete, so you can use this token directly as a Bearer token.");
            }
            log.info("complete-profile rejected: profileToken is malformed, expired or wrongly signed");
            return error(HttpStatus.UNAUTHORIZED, "Invalid or expired profileToken");
        }
        if (isBlank(request.name()) || isBlank(request.phone())) {
            return error(HttpStatus.BAD_REQUEST, "name and phone are required");
        }

        Optional<User> found = userRepository.findByEmail(email.get());
        if (found.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "User not found");
        }
        User user = found.get();
        if (user.isProfileComplete()) {
            return error(HttpStatus.BAD_REQUEST, "Profile already complete");
        }

        user.completeProfile(request.name().trim(), request.phone().trim());
        userRepository.save(user);

        String token = jwtService.generateToken(
                user.getId(), user.getEmail(), user.getRole().name());

        return ResponseEntity.ok(Map.of(
                "token", token,
                "email", user.getEmail(),
                "role", user.getRole().name()
        ));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String msg) {
        return ResponseEntity.status(status).body(Map.of("error", msg));
    }
}
