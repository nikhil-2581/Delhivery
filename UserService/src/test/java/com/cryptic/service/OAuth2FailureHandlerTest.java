package com.cryptic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import static org.junit.jupiter.api.Assertions.*;

class OAuth2FailureHandlerTest {

    @Test
    void failure_returnsJson401_withReason() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();

        new OAuth2FailureHandler(new ObjectMapper()).onAuthenticationFailure(
                new MockHttpServletRequest(), res,
                new OAuth2AuthenticationException("Google email address is not verified"));

        assertEquals(401, res.getStatus());
        assertTrue(res.getContentType().startsWith("application/json"));
        String body = res.getContentAsString();
        assertTrue(body.contains("Google email address is not verified"), body);
        assertTrue(body.contains("OAUTH2_LOGIN_FAILED"), body);
    }
}
