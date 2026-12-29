package com.cryptic.security;

/** The caller, as proven by a verified access token. Never built from request data. */
public record AuthenticatedUser(Long id, String email, String role) {}
