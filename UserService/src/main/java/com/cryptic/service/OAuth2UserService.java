package com.cryptic.service;

import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.OAuth2UserPrincipal;
import org.springframework.http.*;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

@Service
public class OAuth2UserService
        extends DefaultOAuth2UserService {

    private final UserRepository userRepository;

    public OAuth2UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public OAuth2User loadUser(OAuth2UserRequest request)
            throws OAuth2AuthenticationException {

        OAuth2User oAuth2User = super.loadUser(request);
        String provider = request.getClientRegistration().getRegistrationId();

        String email      = extractEmail(oAuth2User, request, provider);
        String providerId = extractProviderId(oAuth2User, provider);

        String name = extractName(oAuth2User, provider);

        User user = userRepository
                .findByProviderAndProviderId(provider, providerId)
                .orElseGet(() -> userRepository.findByEmail(email)
                        .orElseGet(() -> userRepository.save(
                                new User(name, email, provider, providerId))));

        return new OAuth2UserPrincipal(user, oAuth2User.getAttributes());
    }

    String extractEmail(
            OAuth2User user,
            OAuth2UserRequest request,
            String provider) {

        if ("github".equals(provider)) {
            return extractGithubEmail(request);
        }

        // Google: only trust the email if Google says it is verified, because we
        // link OAuth2 logins to existing accounts by email.
        if (!Boolean.TRUE.equals(user.getAttribute("email_verified"))) {
            throw new OAuth2AuthenticationException(
                    "Google email address is not verified"
            );
        }
        String email = user.getAttribute("email");

        if (email == null) {
            throw new OAuth2AuthenticationException(
                    "Google account did not provide an email address"
            );
        }

        return email;
    }

    private String extractProviderId(OAuth2User user, String provider) {
        if ("github".equals(provider)) {
            return user.getAttribute("id").toString();
        }
        return user.getAttribute("sub"); // Google
    }

    private String extractName(OAuth2User user, String provider) {
        String name = user.getAttribute("name");

        if (name != null && !name.isBlank()) {
            return name;
        }

        if ("github".equals(provider)) {
            String login = user.getAttribute("login");

            if (login != null && !login.isBlank()) {
                return login;
            }
        }

        throw new OAuth2AuthenticationException(
                "Unable to determine your name from " + provider
        );
    }

    private String extractGithubEmail(OAuth2UserRequest request) {

        RestTemplate restTemplate = new RestTemplate();

        HttpHeaders headers = new HttpHeaders();

        headers.setBearerAuth(
                request.getAccessToken().getTokenValue()
        );

        headers.setAccept(
                List.of(MediaType.APPLICATION_JSON)
        );

        HttpEntity<Void> entity =
                new HttpEntity<>(headers);

        ResponseEntity<List> response;
        try {
            response = restTemplate.exchange(
                    "https://api.github.com/user/emails",
                    HttpMethod.GET,
                    entity,
                    List.class
            );
        } catch (RestClientException e) {
            // surface as an OAuth2 failure with a readable reason, not a bare 500
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("github_email_error"),
                    "Could not read GitHub emails (is the user:email scope granted?): "
                            + e.getMessage(), e);
        }

        List<Map<String, Object>> emails =
                response.getBody();

        if (emails == null || emails.isEmpty()) {
            throw new OAuth2AuthenticationException(
                    "No email address found for GitHub account"
            );
        }

        // Prefer primary + verified email
        for (Map<String, Object> email : emails) {

            Boolean primary =
                    (Boolean) email.get("primary");

            Boolean verified =
                    (Boolean) email.get("verified");

            if (Boolean.TRUE.equals(primary)
                    && Boolean.TRUE.equals(verified)) {

                return email.get("email").toString();
            }
        }

        // Fallback to any verified email
        for (Map<String, Object> email : emails) {

            Boolean verified =
                    (Boolean) email.get("verified");

            if (Boolean.TRUE.equals(verified)) {
                return email.get("email").toString();
            }
        }

        throw new OAuth2AuthenticationException(
                "GitHub account has no verified email address"
        );
    }
}
