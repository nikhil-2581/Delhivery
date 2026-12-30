package com.cryptic.service;

import com.cryptic.client.NotificationClient;
import com.cryptic.client.UserClient;
import com.cryptic.dto.PlaceOrderRequest;
import com.cryptic.model.*;
import com.cryptic.repo.OrderRepository;
import jakarta.transaction.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Transactional
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserClient userClient;
    private final PricingService pricingService;
    private final OrderStatusService statusService;
    private final NotificationClient notificationClient;

    public OrderService(OrderRepository orderRepository,
                        UserClient userClient,
                        PricingService pricingService,
                        OrderStatusService statusService,
                        NotificationClient notificationClient) {
        this.orderRepository = orderRepository;
        this.userClient = userClient;
        this.pricingService = pricingService;
        this.statusService = statusService;
        this.notificationClient = notificationClient;
    }

    @Transactional
    public Order place(PlaceOrderRequest req) {
        // the order's owner comes from the caller's token, never from the request body
        UserProfile user = userClient.getMe()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Could not load your user profile"));

        Address delivery = userClient.getMyDefaultAddress()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No default address for user: " + user.getId()));

        PricingSummary pricing = pricingService.calculate(req.items(), req.couponCode());

        Order order = new Order(
                user.getId(),
                OrderStatus.PLACED,
                delivery.getLine1() + ", " + delivery.getCity(),
                pricing.subtotal(), pricing.deliveryFee(),
                pricing.discount(), pricing.total()
        );

        req.items().forEach(i ->
                order.getItems().add(new OrderItem(order, i.name(), i.quantity(), i.unitPrice()))
        );

        Order saved = orderRepository.save(order);
        notificationClient.notifyOrderPlaced(user.getEmail(), saved);
        return saved;
    }

    @Transactional
    public Order updateStatus(Long orderId, OrderStatus newStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        statusService.validate(order.getStatus(), newStatus);
        order.updateStatus(newStatus);

        Order saved = orderRepository.save(order);
        userClient.getContact(order.getUserId())
                .ifPresent(u -> notificationClient.notifyStatusChange(u.email(), saved));
        return saved;
    }

    /**
     * A customer cancels their own order. Ownership is checked against the verified
     * caller id; the state machine still decides whether cancelling is allowed.
     */
    @Transactional
    public Order cancelByOwner(Long orderId, Long callerId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        if (!order.getUserId().equals(callerId)) {
            throw new AccessDeniedException("You can only cancel your own orders");
        }

        statusService.validate(order.getStatus(), OrderStatus.CANCELLED);
        order.updateStatus(OrderStatus.CANCELLED);

        Order saved = orderRepository.save(order);
        // the caller is the owner, so their own profile has the email; no DRIVER-only lookup
        userClient.getMe().ifPresent(u -> notificationClient.notifyStatusChange(u.getEmail(), saved));
        return saved;
    }

    public Optional<Order> findById(Long id) {
        return orderRepository.findById(id);
    }

    public List<Order> findByUser(Long userId) {
        return orderRepository.findByUserId(userId);
    }
}
