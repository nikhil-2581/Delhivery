package com.cryptic.dto;

/** Identity comes from the signed profileToken, never from a client-supplied email. */
public record CompleteProfileRequest(
        String profileToken,
        String name,
        String phone
) {}
