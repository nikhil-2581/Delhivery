package com.cryptic.dto;

import com.cryptic.model.User;

/** The minimum a driver or admin needs to notify a customer: no phone, addresses or preferences. */
public record UserContact(Long id, String name, String email) {

    public static UserContact of(User user) {
        return new UserContact(user.getId(), user.getName(), user.getEmail());
    }
}
