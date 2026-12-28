package com.cryptic.service;

import com.cryptic.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class OAuth2UserServiceTest {

    OAuth2UserService service = new OAuth2UserService(mock(UserRepository.class));

    private DefaultOAuth2User google(Map<String, Object> attrs) {
        return new DefaultOAuth2User(AuthorityUtils.createAuthorityList("ROLE_USER"), attrs, "sub");
    }

    @Test
    void google_verifiedEmail_isAccepted() {
        var u = google(Map.of("sub", "1", "email", "a@x.test", "email_verified", true));
        assertEquals("a@x.test", service.extractEmail(u, null, "google"));
    }

    @Test
    void google_unverifiedEmail_isRejected() {
        var u = google(Map.of("sub", "1", "email", "a@x.test", "email_verified", false));
        assertThrows(OAuth2AuthenticationException.class,
                () -> service.extractEmail(u, null, "google"));
    }

    @Test
    void google_missingVerifiedClaim_isRejected() {
        var u = google(Map.of("sub", "1", "email", "a@x.test"));
        assertThrows(OAuth2AuthenticationException.class,
                () -> service.extractEmail(u, null, "google"));
    }
}
