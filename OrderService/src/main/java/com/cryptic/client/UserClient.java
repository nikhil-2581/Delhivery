package com.cryptic.client;

import com.cryptic.model.Address;
import com.cryptic.model.UserProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

import java.util.Map;
import java.util.Optional;

@Component
public class UserClient {
    private final RestTemplate restTemplate;
    private final String userServiceUrl;

    public UserClient(RestTemplate restTemplate,
                      @Value("${user.service.url}") String userServiceUrl) {
        this.restTemplate = restTemplate;
        this.userServiceUrl = userServiceUrl;
    }

    /**
     * Relays the caller's own JWT to UserService (token relay). UserService still
     * validates it itself, so no trust is delegated and no shared session exists.
     * Outside an HTTP request (schedulers, tests) no header is added.
     */
    private HttpEntity<Void> withCallerToken() {
        HttpHeaders headers = new HttpHeaders();
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String auth = attrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null) {
                headers.set(HttpHeaders.AUTHORIZATION, auth);
            }
        }
        return new HttpEntity<>(headers);
    }

    public boolean userExists(Long userId) {
        return getUser(userId).isPresent();
    }

    public Optional<UserProfile> getUser(Long userId) {
        try {
            return Optional.ofNullable(restTemplate.exchange(
                    userServiceUrl + "/users/{id}", HttpMethod.GET, withCallerToken(),
                    UserProfile.class, Map.of("id", userId)).getBody());
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public Optional<Address> getDefaultAddress(Long userId) {
        try {
            return Optional.ofNullable(restTemplate.exchange(
                    userServiceUrl + "/users/{id}/addresses/default", HttpMethod.GET,
                    withCallerToken(), Address.class, Map.of("id", userId)).getBody());
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
