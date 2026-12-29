package com.cryptic.security;

import com.cryptic.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
public class JwtService {

    private static final String USER_ID = "uid";

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(JwtProperties props) {
        this.key = Keys.hmacShaKeyFor(
                props.getSecret().getBytes(StandardCharsets.UTF_8));
        this.expirationMs = props.getExpirationMs();
    }

    public String generateToken(Long userId, String email, String role) {
        return Jwts.builder()
                .subject(email)
                .claim(USER_ID, userId)
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(key)
                .compact();
    }

    private static final String PURPOSE = "purpose";
    private static final String PROFILE_COMPLETION = "PROFILE_COMPLETION";
    private static final long PROFILE_TOKEN_TTL_MS = 10 * 60 * 1000;

    /**
     * Short-lived token proving "this browser just authenticated with Google/GitHub as
     * this email". It carries no role, so it can never be used as an access token.
     */
    public String generateProfileToken(String email) {
        return generateProfileToken(email, PROFILE_TOKEN_TTL_MS);
    }

    String generateProfileToken(String email, long ttlMs) {
        return Jwts.builder()
                .subject(email)
                .claim(PURPOSE, PROFILE_COMPLETION)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttlMs))
                .signWith(key)
                .compact();
    }

    /** Email from a valid, unexpired profile-completion token, or empty. */
    public java.util.Optional<String> extractProfileEmail(String token) {
        try {
            Claims c = extractClaims(token);
            if (PROFILE_COMPLETION.equals(c.get(PURPOSE, String.class))) {
                return java.util.Optional.ofNullable(c.getSubject());
            }
            return java.util.Optional.empty();
        } catch (JwtException | IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    public Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Long extractUserId(String token) {
        return userId(extractClaims(token));
    }

    // JSON numbers may be parsed as Integer or Long, so read through Number
    private static Long userId(Claims claims) {
        Number id = claims.get(USER_ID, Number.class);
        return id == null ? null : id.longValue();
    }

    public String extractEmail(String token) {
        return extractClaims(token).getSubject();
    }

    public String extractRole(String token) {
        return extractClaims(token).get("role", String.class);
    }

    public boolean isValid(String token) {
        try {
            Claims c = extractClaims(token);
            // access tokens carry a role and a user id; profile-completion tokens must not pass here
            return c.get("role", String.class) != null && userId(c) != null
                    && c.get(PURPOSE) == null;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
