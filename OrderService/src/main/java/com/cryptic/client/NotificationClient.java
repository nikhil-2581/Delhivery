package com.cryptic.client;

import com.cryptic.model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

@Component
public class NotificationClient {
    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);
    private final RestTemplate restTemplate;
    private final String notificationUrl;

    public NotificationClient(RestTemplate restTemplate,
                              @Value("${notification.service.url}") String notificationUrl) {
        this.restTemplate = restTemplate;
        this.notificationUrl = notificationUrl;
    }

    public void notifyOrderPlaced(String email, Order order) {
        send(email,
                "Order #" + order.getId() + " placed!",
                "Total: ₹" + order.getTotal());
    }

    public void notifyStatusChange(String email, Order order) {
        send(email,
                "Order #" + order.getId() + " update",
                "Status is now: " + order.getStatus());
    }

    private void send(String email, String subject, String body) {
        try {
            restTemplate.postForObject(
                    notificationUrl + "/notifications/send",
                    Map.of("recipient", email, "channel", "EMAIL",
                            "subject", subject, "body", body),
                    Map.class
            );
        } catch (Exception e) {
            // notification failure must never break order flow, but it must be visible
            log.warn("Notification to {} failed: {}", email, e.getMessage());
        }
    }
}