package com.cryptic.client;

import com.cryptic.model.Address;
import com.cryptic.model.UserContact;
import com.cryptic.model.UserProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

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

    /** The caller's own profile. UserService derives the user from the relayed token. */
    public Optional<UserProfile> getMe() {
        return get("/users/me", UserProfile.class);
    }

    public Optional<Address> getMyDefaultAddress() {
        return get("/users/me/addresses/default", Address.class);
    }

    /** Another user's name and email. UserService allows this for DRIVER and ADMIN only. */
    public Optional<UserContact> getContact(Long userId) {
        return get("/users/{id}/contact", UserContact.class, userId);
    }

    private <T> Optional<T> get(String path, Class<T> type, Object... uriVariables) {
        try {
            return Optional.ofNullable(restTemplate.exchange(
                    userServiceUrl + path, HttpMethod.GET, withCallerToken(),
                    type, uriVariables).getBody());
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
