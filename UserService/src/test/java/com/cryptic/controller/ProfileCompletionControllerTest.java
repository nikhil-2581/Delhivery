package com.cryptic.controller;

import com.cryptic.config.JwtProperties;
import com.cryptic.config.SecurityConfig;
import com.cryptic.controllers.ProfileCompletionController;
import com.cryptic.model.Role;
import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.JwtService;
import com.cryptic.service.OAuth2SuccessHandler;
import com.cryptic.service.OAuth2UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Uses the real JwtService so token purposes are genuinely exercised. */
@WebMvcTest(ProfileCompletionController.class)
@Import({SecurityConfig.class, JwtService.class, JwtProperties.class})
class ProfileCompletionControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtService jwtService;
    @MockBean UserRepository userRepository;
    @MockBean OAuth2UserService oAuth2UserService;
    @MockBean OAuth2SuccessHandler oAuth2SuccessHandler;
    @MockBean com.cryptic.service.OAuth2FailureHandler oAuth2FailureHandler;

    private ResultActions complete(String profileToken, String name, String phone) throws Exception {
        String body = String.format(
                "{\"profileToken\":%s,\"name\":%s,\"phone\":%s}",
                q(profileToken), q(name), q(phone));
        return mockMvc.perform(post("/auth/oauth2/complete-profile")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String q(String s) { return s == null ? "null" : "\"" + s + "\""; }

    private User incompleteGoogleUser() {
        return new User("Alice G", "alice@example.com", "google", "sub-1");
    }

    @Test
    void validProfileToken_completesProfile_andReturnsAccessToken() throws Exception {
        User u = incompleteGoogleUser();
        org.springframework.test.util.ReflectionTestUtils.setField(u, "id", 7L);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(u));

        String body = complete(jwtService.generateProfileToken("alice@example.com"), "Alice", "9000000001")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn().getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");
        org.junit.jupiter.api.Assertions.assertTrue(jwtService.isValid(token));
        org.junit.jupiter.api.Assertions.assertEquals(7L, jwtService.extractUserId(token));

        verify(userRepository).save(u);
        org.junit.jupiter.api.Assertions.assertTrue(u.isProfileComplete());
        org.junit.jupiter.api.Assertions.assertEquals("9000000001", u.getPhone());
    }

    @Test
    void missingToken_returns401() throws Exception {
        complete(null, "Alice", "9000000001").andExpect(status().isUnauthorized());
        verify(userRepository, never()).save(any());
    }

    @Test
    void garbageToken_returns401() throws Exception {
        complete("not-a-jwt", "Alice", "9000000001").andExpect(status().isUnauthorized());
    }

    @Test
    void accessTokenUsedAsProfileToken_returns401_withHelpfulMessage() throws Exception {
        complete(jwtService.generateToken(1L, "alice@example.com", "CUSTOMER"), "Alice", "9000000001")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("access token")));
    }

    @Test
    void blankPhone_returns400() throws Exception {
        complete(jwtService.generateProfileToken("alice@example.com"), "Alice", " ")
                .andExpect(status().isBadRequest());
        verify(userRepository, never()).save(any());
    }

    @Test
    void alreadyComplete_returns400() throws Exception {
        User done = new User("Alice", "alice@example.com", "9000000001", "hash", Role.CUSTOMER);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(done));

        complete(jwtService.generateProfileToken("alice@example.com"), "Alice", "9000000001")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Profile already complete"));
    }

    @Test
    void unknownUser_returns400_notServerError() throws Exception {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        complete(jwtService.generateProfileToken("ghost@example.com"), "G", "1")
                .andExpect(status().isBadRequest());
    }
}
