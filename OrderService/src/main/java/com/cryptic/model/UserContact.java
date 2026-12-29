package com.cryptic.model;

/** Mirror DTO of UserService's contact response, used to notify an order's owner. */
public record UserContact(Long id, String name, String email) {}
