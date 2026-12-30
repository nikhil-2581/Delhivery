package com.cryptic.service;

import com.cryptic.client.NotificationClient;
import com.cryptic.client.UserClient;
import com.cryptic.dto.OrderItemRequest;
import com.cryptic.dto.PlaceOrderRequest;
import com.cryptic.model.*;
import com.cryptic.repo.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class OrderServiceTest {

    @Mock UserClient userClient;
    @Mock NotificationClient notificationClient;
    @Mock OrderRepository orderRepository;
    @Spy PricingService pricingService = new PricingService();
    @Spy  OrderStatusService statusService = new OrderStatusService();

    @InjectMocks
    OrderService orderService;

    private UserProfile alice;
    private Address defaultAddress;

    @BeforeEach
    void setUp() {
        defaultAddress = new Address(1L, "Home", "12 MG Road", "Bengaluru", "560001", true);
        alice = new UserProfile(
                1L, "Alice", "alice@example.com", "9000000001",
                List.of(defaultAddress),
                new FoodPreferences(false, List.of(), List.of())
        );
    }

    private Order savedOrder(Long id, OrderStatus status) {
        Order o = new Order(1L, status, "12 MG Road, Bengaluru",
                new BigDecimal("360.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("360.00"));
        return o;
    }

    @Test
    void place_validRequest_createsOrderWithPricing() {
        when(userClient.getMe()).thenReturn(Optional.of(alice));
        when(userClient.getMyDefaultAddress()).thenReturn(Optional.of(defaultAddress));
        when(orderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        PlaceOrderRequest req = new PlaceOrderRequest(
                List.of(new OrderItemRequest("Butter Chicken", 2, new BigDecimal("180.00"))),
                null
        );

        Order result = orderService.place(req);

        assertThat(result.getUserId()).isEqualTo(1L);
        assertThat(result.getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(result.getSubtotal()).isEqualTo(new BigDecimal("360.00"));
        assertThat(result.getDeliveryAddress()).contains("Bengaluru");
        verify(notificationClient).notifyOrderPlaced(eq("alice@example.com"), any());
    }

    @Test
    void place_unknownUser_throwsException() {
        when(userClient.getMe()).thenReturn(Optional.empty());

        PlaceOrderRequest req = new PlaceOrderRequest(
                List.of(new OrderItemRequest("Item", 1, new BigDecimal("100.00"))), null);

        assertThatThrownBy(() -> orderService.place(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Could not load your user profile");

        verifyNoInteractions(notificationClient);
    }

    @Test
    void place_noDefaultAddress_throwsException() {
        when(userClient.getMe()).thenReturn(Optional.of(alice));
        when(userClient.getMyDefaultAddress()).thenReturn(Optional.empty());

        PlaceOrderRequest req = new PlaceOrderRequest(
                List.of(new OrderItemRequest("Item", 1, new BigDecimal("100.00"))), null);

        assertThatThrownBy(() -> orderService.place(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No default address");
    }

    @Test
    void updateStatus_legalTransition_updatesOrder() {
        Order existing = new Order(1L, OrderStatus.PLACED,
                "12 MG Road, Bengaluru",
                new BigDecimal("80.00"),
                new BigDecimal("30.00"),
                new BigDecimal("0.00"),
                new BigDecimal("110.00"));

        when(orderRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(orderRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(userClient.getContact(1L)).thenReturn(Optional.of(
                new UserContact(1L, "Alice", "alice@example.com")));

        Order confirmed = orderService.updateStatus(1L, OrderStatus.CONFIRMED);

        assertThat(confirmed.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        verify(notificationClient).notifyStatusChange(eq("alice@example.com"), any());
    }

    @Test
    void updateStatus_illegalTransition_throwsAndDoesNotNotify() {
        Order existing = new Order(1L, OrderStatus.PREPARING,
                "12 MG Road, Bengaluru",
                new BigDecimal("80.00"),
                new BigDecimal("30.00"),
                new BigDecimal("0.00"),
                new BigDecimal("110.00"));

        when(orderRepository.findById(1L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orderService.updateStatus(1L, OrderStatus.CANCELLED))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(notificationClient);
    }

    @Test
    void findByUser_returnsOnlyOrdersForThatUser() {
        Order o1 = new Order(1L, OrderStatus.PLACED, "Addr",
                new BigDecimal("100.00"),
                new BigDecimal("30.00"),
                new BigDecimal("0.00"),
                new BigDecimal("130.00"));
        Order o2 = new Order(1L, OrderStatus.PLACED, "Addr",
                new BigDecimal("50.00"),
                new BigDecimal("30.00"),
                new BigDecimal("0.00"),
                new BigDecimal("80.00"));

        when(orderRepository.findByUserId(1L)).thenReturn(List.of(o1, o2));
        when(orderRepository.findByUserId(2L)).thenReturn(List.of());

        assertThat(orderService.findByUser(1L)).hasSize(2);
        assertThat(orderService.findByUser(2L)).isEmpty();
    }

    private Order aliceOrder(OrderStatus status) {
        return new Order(1L, status, "12 MG Road, Bengaluru",
                new BigDecimal("80.00"), new BigDecimal("30.00"),
                new BigDecimal("0.00"), new BigDecimal("110.00"));
    }

    @Test
    void cancelByOwner_placedOrder_cancelsAndNotifiesOwner() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(aliceOrder(OrderStatus.PLACED)));
        when(orderRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(userClient.getMe()).thenReturn(Optional.of(alice));

        Order cancelled = orderService.cancelByOwner(1L, 1L);

        assertThat(cancelled.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(notificationClient).notifyStatusChange(eq("alice@example.com"), any());
    }

    @Test
    void cancelByOwner_someoneElsesOrder_isDeniedAndUnchanged() {
        Order order = aliceOrder(OrderStatus.PLACED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelByOwner(1L, 2L))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(notificationClient);
    }

    @Test
    void cancelByOwner_afterPreparing_isRejectedByStateMachine() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(aliceOrder(OrderStatus.PREPARING)));

        assertThatThrownBy(() -> orderService.cancelByOwner(1L, 1L))
                .isInstanceOf(IllegalStateException.class);
        verify(orderRepository, never()).save(any());
    }
}
