package com.cryptic.dto;

public record CompleteProfileRequest(
        String email,
        String name,
        String phone
) {}
