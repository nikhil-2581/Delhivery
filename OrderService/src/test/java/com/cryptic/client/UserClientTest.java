package com.cryptic.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class UserClientTest {

    private static final String USER_JSON =
            "{\"id\":1,\"name\":\"Alice\",\"email\":\"alice@example.com\",\"phone\":\"9000000001\"}";

    MockRestServiceServer server;
    UserClient client;

    @BeforeEach
    void setUp() {
        RestTemplate rt = new RestTemplate();
        server = MockRestServiceServer.createServer(rt);
        client = new UserClient(rt, "http://user-service");
    }

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void getMe_forwardsCallersBearerToken() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer abc.def.ghi");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        server.expect(requestTo("http://user-service/users/me"))
                .andExpect(header("Authorization", "Bearer abc.def.ghi"))
                .andRespond(withSuccess(USER_JSON, MediaType.APPLICATION_JSON));

        assertEquals("Alice", client.getMe().orElseThrow().getName());
        server.verify();
    }

    @Test
    void getMe_withoutRequestContext_sendsNoAuthorizationHeader() {
        server.expect(requestTo("http://user-service/users/me"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess(USER_JSON, MediaType.APPLICATION_JSON));

        assertTrue(client.getMe().isPresent());
        server.verify();
    }

    @Test
    void getMe_whenUserServiceRejects_returnsEmpty() {
        server.expect(requestTo("http://user-service/users/me"))
                .andRespond(withUnauthorizedRequest());

        assertTrue(client.getMe().isEmpty());
    }

    @Test
    void getMyDefaultAddress_forwardsToken() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer t");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        server.expect(requestTo("http://user-service/users/me/addresses/default"))
                .andExpect(header("Authorization", "Bearer t"))
                .andRespond(withSuccess(
                        "{\"id\":1,\"label\":\"Home\",\"line1\":\"12 MG Road\",\"city\":\"Bengaluru\",\"pincode\":\"560001\",\"isDefault\":true}",
                        MediaType.APPLICATION_JSON));

        assertTrue(client.getMyDefaultAddress().isPresent());
        server.verify();
    }

    @Test
    void getContact_callsTheNarrowEndpoint() {
        server.expect(requestTo("http://user-service/users/1/contact"))
                .andRespond(withSuccess(
                        "{\"id\":1,\"name\":\"Alice\",\"email\":\"alice@example.com\"}",
                        MediaType.APPLICATION_JSON));

        assertEquals("alice@example.com", client.getContact(1L).orElseThrow().email());
        server.verify();
    }
}
