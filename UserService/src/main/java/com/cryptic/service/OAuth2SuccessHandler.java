package com.cryptic.service;

import com.cryptic.model.User;
import com.cryptic.security.JwtService;
import com.cryptic.security.OAuth2UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public OAuth2SuccessHandler(JwtService jwtService,
                                ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication)
            throws IOException {

        OAuth2UserPrincipal principal =
                (OAuth2UserPrincipal) authentication.getPrincipal();

        User user = principal.getUser();

        System.out.println(
                ">>> OAuth2SuccessHandler invoked for: "
                        + user.getEmail()
                        + ", provider=" + user.getProvider()
                        + ", profileComplete="
                        + user.isProfileComplete()
        );

        response.setContentType("application/json");

        if (!user.isProfileComplete()) {

            response.setStatus(HttpServletResponse.SC_ACCEPTED);

            objectMapper.writeValue(
                    response.getWriter(),
                    Map.of(
                            "status", "PROFILE_INCOMPLETE",
                            "email", user.getEmail(),
                            "provider", user.getProvider(),
                            "message",
                            "Please complete your profile to continue"
                    )
            );

            return;
        }

        String token = jwtService.generateToken(
                user.getEmail(),
                user.getRole().name()
        );

        response.setStatus(HttpServletResponse.SC_OK);

        objectMapper.writeValue(
                response.getWriter(),
                Map.of(
                        "token", token,
                        "email", user.getEmail(),
                        "role", user.getRole().name(),
                        "provider",
                        user.getProvider() != null
                                ? user.getProvider()
                                : "local"
                )
        );
    }
}
