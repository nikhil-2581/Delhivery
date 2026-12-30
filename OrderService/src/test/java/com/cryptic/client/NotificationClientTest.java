package com.cryptic.client;

import com.cryptic.model.Order;
import com.cryptic.model.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Rule 5: a notification failure must never surface to the order flow. */
class NotificationClientTest {

    MockRestServiceServer server;
    NotificationClient client;
    final Order order = new Order(1L, OrderStatus.PLACED, "12 MG Road, Bengaluru",
            new BigDecimal("500.00"), new BigDecimal("0.00"),
            new BigDecimal("50.00"), new BigDecimal("450.00"));

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new NotificationClient(restTemplate, "http://notif");
    }

    @Test
    void sendsOrderPlacedEmail() {
        server.expect(requestTo("http://notif/notifications/send"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.recipient").value("alice@example.com"))
                .andExpect(jsonPath("$.channel").value("EMAIL"))
                .andRespond(withSuccess("{\"status\":\"SENT\"}", MediaType.APPLICATION_JSON));

        client.notifyOrderPlaced("alice@example.com", order);

        server.verify();
    }

    @Test
    void serverError_isSwallowed() {
        server.expect(requestTo("http://notif/notifications/send")).andRespond(withServerError());

        assertDoesNotThrow(() -> client.notifyOrderPlaced("alice@example.com", order));
    }

    @Test
    void serviceDownOrTimedOut_isSwallowed() {
        server.expect(requestTo("http://notif/notifications/send"))
                .andRespond(request -> { throw new ResourceAccessException("Read timed out"); });

        assertDoesNotThrow(() -> client.notifyStatusChange("alice@example.com", order));
    }
}
