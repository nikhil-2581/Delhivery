package com.cryptic.security;

import com.cryptic.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    JwtService jwt;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties();
        props.setSecret("test-secret-key-for-unit-tests-only-32-chars-min");
        jwt = new JwtService(props);
    }

    @Test
    void accessToken_isValid_andCarriesEmailAndRole() {
        String t = jwt.generateToken(7L, "a@x.test", "CUSTOMER");
        assertTrue(jwt.isValid(t));
        assertEquals("a@x.test", jwt.extractEmail(t));
        assertEquals("CUSTOMER", jwt.extractRole(t));
        assertEquals(7L, jwt.extractUserId(t));
    }

    @Test
    void accessTokenWithoutUserId_isRejected() {
        // tokens issued before the uid claim existed
        assertFalse(jwt.isValid(jwt.generateToken(null, "a@x.test", "CUSTOMER")));
    }

    @Test
    void profileToken_isNotAValidAccessToken() {
        String t = jwt.generateProfileToken("a@x.test");
        assertFalse(jwt.isValid(t), "profile token must never authenticate API calls");
    }

    @Test
    void profileToken_yieldsEmail() {
        String t = jwt.generateProfileToken("a@x.test");
        assertEquals("a@x.test", jwt.extractProfileEmail(t).orElseThrow());
    }

    @Test
    void accessToken_isNotAValidProfileToken() {
        String t = jwt.generateToken(7L, "a@x.test", "CUSTOMER");
        assertTrue(jwt.extractProfileEmail(t).isEmpty());
    }

    @Test
    void expiredProfileToken_isRejected() {
        String t = jwt.generateProfileToken("a@x.test", -1000);
        assertTrue(jwt.extractProfileEmail(t).isEmpty());
    }

    @Test
    void tamperedToken_isRejected() {
        String t = jwt.generateProfileToken("a@x.test");
        assertTrue(jwt.extractProfileEmail(t.substring(0, t.length() - 2) + "xx").isEmpty());
        assertTrue(jwt.extractProfileEmail("not-a-jwt").isEmpty());
    }
}
