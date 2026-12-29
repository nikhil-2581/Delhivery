package com.cryptic.controller;

import com.cryptic.config.SecurityConfig;
import com.cryptic.controllers.AuthController;
import com.cryptic.controllers.ProfileCompletionController;
import com.cryptic.controllers.UserController;
import com.cryptic.dto.AuthResponse;
import com.cryptic.model.Role;
import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.JwtService;
import com.cryptic.service.AuthService;
import com.cryptic.service.OAuth2SuccessHandler;
import com.cryptic.service.OAuth2UserService;
import com.cryptic.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Verifies the two filter chains: stateless JWT API and the OAuth2 redirect flow. */
@WebMvcTest(controllers = {
        AuthController.class, UserController.class, ProfileCompletionController.class})
@Import(SecurityConfig.class)
class SecurityConfigTest {

    @Autowired MockMvc mockMvc;

    @MockBean AuthService authService;
    @MockBean UserService userService;
    @MockBean UserRepository userRepository;
    @MockBean JwtService jwtService;
    @MockBean OAuth2UserService oAuth2UserService;
    @MockBean OAuth2SuccessHandler oAuth2SuccessHandler;
    @MockBean com.cryptic.service.OAuth2FailureHandler oAuth2FailureHandler;

    private static final String LOGIN_BODY =
            "{\"email\":\"alice@example.com\",\"password\":\"pw\"}";

    @Test
    void login_isPublic_andReturnsToken_notARedirect() throws Exception {
        when(authService.login(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new AuthResponse("tok", "alice@example.com", "CUSTOMER"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("tok"));
    }

    @Test
    void login_badCredentials_returns401() throws Exception {
        when(authService.login(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new IllegalArgumentException("Invalid email or password"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
    }

    @Test
    void completeProfile_isReachableWithoutJwt() throws Exception {
        User done = new User("Alice", "alice@example.com", "9000000001", "hash", Role.CUSTOMER);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(done));
        when(jwtService.extractProfileEmail("pt")).thenReturn(Optional.of("alice@example.com"));

        // 400 "already complete" proves the request reached the controller (no 401/302)
        mockMvc.perform(post("/auth/oauth2/complete-profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileToken\":\"pt\",\"name\":\"A\",\"phone\":\"1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void protectedEndpoint_withoutToken_returns401_notRedirect() throws Exception {
        mockMvc.perform(get("/users/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_withValidToken_returns200() throws Exception {
        when(jwtService.isValid("good")).thenReturn(true);
        when(jwtService.extractUserId("good")).thenReturn(1L);
        when(jwtService.extractEmail("good")).thenReturn("alice@example.com");
        when(jwtService.extractRole("good")).thenReturn("CUSTOMER");
        when(userService.findById(1L)).thenReturn(Optional.of(
                new User("Alice", "alice@example.com", "9000000001", "hash", Role.CUSTOMER)));

        mockMvc.perform(get("/users/1").header("Authorization", "Bearer good"))
                .andExpect(status().isOk());
    }

    @Test
    void protectedEndpoint_withInvalidToken_returns401() throws Exception {
        when(jwtService.isValid("bad")).thenReturn(false);

        mockMvc.perform(get("/users/1").header("Authorization", "Bearer bad"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void oauth2Authorization_redirectsToProvider() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/github"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        org.hamcrest.Matchers.startsWith("https://github.com/login/oauth/authorize")));
    }
}
