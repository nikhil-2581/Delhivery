package com.cryptic.dto;

/** Body of POST /users/me/addresses. The owner comes from the token, never from the body. */
public record AddAddressRequest(
        String label,
        String line1,
        String city,
        String pincode,
        Boolean isDefault      // optional; the first address is always the default
) {}
