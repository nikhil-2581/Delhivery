package com.cryptic.controllers;

import com.cryptic.dto.CompleteProfileRequest;
import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.JwtService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth/oauth2")
public class ProfileCompletionController {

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
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new IllegalArgumentException(
                        "User not found: " + request.email()));

        if (user.isProfileComplete()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Profile already complete"));
        }

        user.completeProfile(request.name(), request.phone());
        userRepository.save(user);

        String token = jwtService.generateToken(
                user.getEmail(), user.getRole().name());

        return ResponseEntity.ok(Map.of(
                "token", token,
                "email", user.getEmail(),
                "role", user.getRole().name()
        ));
    }

}
