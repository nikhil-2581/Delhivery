package com.cryptic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * Returns a JSON 401 describing why the OAuth2 login failed, instead of Spring's
 * default redirect to a generated /login?error page that hides the reason.
 */
@Component
public class OAuth2FailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(OAuth2FailureHandler.class);
    private final ObjectMapper objectMapper;

    public OAuth2FailureHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception)
            throws IOException {
        log.warn("OAuth2 login failed: {}", describe(exception), exception);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        objectMapper.writeValue(response.getWriter(), Map.of(
                "error", "OAUTH2_LOGIN_FAILED",
                "message", describe(exception)));
    }

    /** OAuth2AuthenticationException(String) stores its text as the error code, not the message. */
    static String describe(AuthenticationException e) {
        if (e instanceof OAuth2AuthenticationException oe && oe.getError() != null) {
            OAuth2Error err = oe.getError();
            if (err.getDescription() != null) {
                return err.getDescription();
            }
            return err.getErrorCode();
        }
        return String.valueOf(e.getMessage());
    }
}
