package com.cryptic.controller;

import com.cryptic.config.SecurityConfig;
import com.cryptic.model.Order;
import com.cryptic.model.OrderItem;
import com.cryptic.model.OrderStatus;
import com.cryptic.model.PricingSummary;
import com.cryptic.security.AuthenticatedUser;
import com.cryptic.security.JwtService;
import com.cryptic.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)   // test the real role rules, not a security-free slice
public class OrderControllerTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean OrderService orderService;
    @MockBean JwtService jwtService;   // required by the real JwtAuthFilter

    private Order sampleOrder(OrderStatus status) {
        return new Order(
                1L, status, "12 MG Road, Bengaluru",
                new BigDecimal("360.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("360.00")
        );
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void placeOrder_validRequest_returns200() throws Exception {
        when(orderService.place(any())).thenReturn(sampleOrder(OrderStatus.PLACED));

        String body = """
            {
              "items": [{"name": "Butter Chicken", "quantity": 2, "unitPrice": 180.0}],
              "couponCode": null
            }
            """;

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.total").value(360.0));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void placeOrder_profileUnavailable_returns400() throws Exception {
        when(orderService.place(any()))
                .thenThrow(new IllegalArgumentException("Could not load your user profile"));

        String body = """
            {"items": [{"name": "X", "quantity": 1, "unitPrice": 100.0}]}
            """;

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Could not load your user profile"));
    }

    @Test
    void getOrder_exists_returns200() throws Exception {
        when(orderService.findById(1L)).thenReturn(Optional.of(sampleOrder(OrderStatus.CONFIRMED)));

        mockMvc.perform(get("/orders/1").with(caller(1L, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void getOrder_notFound_returns404() throws Exception {
        when(orderService.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/orders/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "DRIVER")
    void updateStatus_legalTransition_returns200() throws Exception {
        when(orderService.updateStatus(1L, OrderStatus.CONFIRMED))
                .thenReturn(sampleOrder(OrderStatus.CONFIRMED));

        mockMvc.perform(patch("/orders/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @WithMockUser(roles = "DRIVER")
    void updateStatus_illegalTransition_returns400() throws Exception {
        when(orderService.updateStatus(any(), any()))
                .thenThrow(new IllegalStateException("Cannot transition from PREPARING to CANCELLED"));

        mockMvc.perform(patch("/orders/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Cannot transition from PREPARING to CANCELLED"));
    }

    // ---- authorization rules (Edition 4) ----

    private static final String PLACE_BODY =
            "{\"items\": [{\"name\": \"X\", \"quantity\": 1, \"unitPrice\": 100.0}]}";

    @Test
    void placeOrder_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(PLACE_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DRIVER")
    void placeOrder_asDriver_returns403() throws Exception {
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(PLACE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void updateStatus_asCustomer_returns403() throws Exception {
        mockMvc.perform(patch("/orders/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void updateStatus_asAdmin_isAllowed() throws Exception {
        when(orderService.updateStatus(1L, OrderStatus.CONFIRMED))
                .thenReturn(sampleOrder(OrderStatus.CONFIRMED));

        mockMvc.perform(patch("/orders/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isOk());
    }

    // ---- ownership rules: sampleOrder belongs to user 1 ----

    private static RequestPostProcessor caller(long id, String role) {
        return authentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(id, "caller@example.com", role), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void getOrder_isForOwnerDriverAndAdmin() throws Exception {
        when(orderService.findById(1L)).thenReturn(Optional.of(sampleOrder(OrderStatus.PLACED)));

        mockMvc.perform(get("/orders/1").with(caller(2L, "CUSTOMER"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/orders/1").with(caller(50L, "DRIVER"))).andExpect(status().isOk());
        mockMvc.perform(get("/orders/1").with(caller(99L, "ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void getOrdersByUser_isForSelfAndAdmin() throws Exception {
        when(orderService.findByUser(1L)).thenReturn(List.of(sampleOrder(OrderStatus.PLACED)));

        mockMvc.perform(get("/orders/user/1").with(caller(1L, "CUSTOMER"))).andExpect(status().isOk());
        mockMvc.perform(get("/orders/user/1").with(caller(99L, "ADMIN"))).andExpect(status().isOk());
        mockMvc.perform(get("/orders/user/1").with(caller(2L, "CUSTOMER"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/orders/user/1").with(caller(50L, "DRIVER"))).andExpect(status().isForbidden());
    }

    @Test
    void cancelOrder_ownerCustomer_returns200() throws Exception {
        when(orderService.cancelByOwner(1L, 1L)).thenReturn(sampleOrder(OrderStatus.CANCELLED));

        mockMvc.perform(post("/orders/1/cancel").with(caller(1L, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancelOrder_notOwner_returns403() throws Exception {
        when(orderService.cancelByOwner(1L, 2L)).thenThrow(
                new org.springframework.security.access.AccessDeniedException("not yours"));

        mockMvc.perform(post("/orders/1/cancel").with(caller(2L, "CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void cancelOrder_tooLate_returns400() throws Exception {
        when(orderService.cancelByOwner(1L, 1L)).thenThrow(
                new IllegalStateException("Cannot transition from PREPARING to CANCELLED"));

        mockMvc.perform(post("/orders/1/cancel").with(caller(1L, "CUSTOMER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Cannot transition from PREPARING to CANCELLED"));
    }

    @Test
    void cancelOrder_unknownOrder_returns404() throws Exception {
        when(orderService.cancelByOwner(9L, 1L)).thenThrow(new IllegalArgumentException("Order not found: 9"));

        mockMvc.perform(post("/orders/9/cancel").with(caller(1L, "CUSTOMER")))
                .andExpect(status().isNotFound());
    }

    @Test
    void cancelOrder_isForCustomersOnly() throws Exception {
        mockMvc.perform(post("/orders/1/cancel").with(caller(50L, "DRIVER"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/orders/1/cancel")).andExpect(status().isUnauthorized());
        verifyNoInteractions(orderService);
    }
}
