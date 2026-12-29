package com.cryptic.service;

import com.cryptic.config.JwtProperties;
import com.cryptic.model.Role;
import com.cryptic.model.User;
import com.cryptic.security.JwtService;
import com.cryptic.security.OAuth2UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OAuth2SuccessHandlerTest {

    ObjectMapper mapper = new ObjectMapper();
    JwtService jwt = jwtService();
    OAuth2SuccessHandler handler = new OAuth2SuccessHandler(jwt, mapper);

    private static JwtService jwtService() {
        JwtProperties p = new JwtProperties();
        p.setSecret("test-secret-key-for-unit-tests-only-32-chars-min");
        return new JwtService(p);
    }

    private MockHttpServletResponse run(User u) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(new MockHttpServletRequest(), res,
                new TestingAuthenticationToken(new OAuth2UserPrincipal(u, Map.of()), null));
        return res;
    }

    @Test
    void newOAuth2User_gets202_withProfileToken_andNoAccessToken() throws Exception {
        MockHttpServletResponse res = run(new User("G", "g@x.test", "google", "1"));

        assertEquals(202, res.getStatus());
        JsonNode body = mapper.readTree(res.getContentAsString());
        assertEquals("PROFILE_INCOMPLETE", body.get("status").asText());
        assertNull(body.get("token"), "no access token before the profile is complete");
        assertEquals("g@x.test",
                jwt.extractProfileEmail(body.get("profileToken").asText()).orElseThrow());
    }

    @Test
    void completeUser_gets200_withAccessToken() throws Exception {
        User u = new User("G", "g@x.test", "google", "1");
        u.completeProfile("Gee", "9000000001");
        org.springframework.test.util.ReflectionTestUtils.setField(u, "id", 7L);

        MockHttpServletResponse res = run(u);

        assertEquals(200, res.getStatus());
        JsonNode body = mapper.readTree(res.getContentAsString());
        assertTrue(jwt.isValid(body.get("token").asText()));
        assertEquals(7L, jwt.extractUserId(body.get("token").asText()));
        assertEquals("CUSTOMER", body.get("role").asText());
    }
}
