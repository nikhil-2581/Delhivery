package com.cryptic.security;

import com.cryptic.config.JwtProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRET = "test-secret-key-for-unit-tests-only-32-chars-min";

    private JwtService service() {
        JwtProperties p = new JwtProperties();
        p.setSecret(SECRET);
        return new JwtService(p);
    }

    @Test
    void tokenWithRole_isValid() {
        JwtService s = service();
        assertTrue(s.isValid(s.generateToken("a@x.test", "CUSTOMER")));
    }

    @Test
    void validlySignedTokenWithoutRole_isRejected() {
        // e.g. UserService's profile-completion token: same secret, no role claim
        String roleless = Jwts.builder()
                .subject("a@x.test")
                .claim("purpose", "PROFILE_COMPLETION")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertFalse(service().isValid(roleless));
    }
}
