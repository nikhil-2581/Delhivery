package com.cryptic.dto;

import java.util.List;

public record PlaceOrderRequest(
        List<OrderItemRequest> items,
        String couponCode         // nullable
) {}
