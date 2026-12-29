package com.cryptic.controller;

import com.cryptic.config.JwtProperties;
import com.cryptic.config.SecurityConfig;
import com.cryptic.controllers.UserController;
import com.cryptic.security.JwtAuthFilter;
import com.cryptic.security.JwtService;
import com.cryptic.service.OAuth2FailureHandler;
import com.cryptic.service.OAuth2SuccessHandler;
import com.cryptic.service.OAuth2UserService;
import com.cryptic.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Needs a real server: Tomcat re-dispatches a 403 to /error, where the JWT filter does
 * not run again. MockMvc skips that step and would hide a 403 turning into a 401.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = ForbiddenStatusTest.WebOnly.class)
class ForbiddenStatusTest {

    @Configuration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class, FlywayAutoConfiguration.class})
    @Import({UserController.class, SecurityConfig.class, JwtAuthFilter.class,
            JwtService.class, JwtProperties.class})
    static class WebOnly {}

    @Autowired TestRestTemplate http;
    @Autowired JwtService jwtService;
    @MockBean UserService userService;
    @MockBean OAuth2UserService oAuth2UserService;
    @MockBean OAuth2SuccessHandler oAuth2SuccessHandler;
    @MockBean OAuth2FailureHandler oAuth2FailureHandler;

    @Test
    void authenticatedButNotAllowed_is403_andNoToken_is401() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(jwtService.generateToken(2L, "bob@example.com", "CUSTOMER"));

        assertEquals(403, http.exchange("/users/1/contact", HttpMethod.GET,
                new HttpEntity<>(headers), String.class).getStatusCode().value());
        assertEquals(401, http.getForEntity("/users/1/contact", String.class)
                .getStatusCode().value());
    }
}
