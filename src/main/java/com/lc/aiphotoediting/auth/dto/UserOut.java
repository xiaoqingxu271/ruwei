package com.lc.aiphotoediting.auth.dto;

import com.lc.aiphotoediting.auth.User;

import java.util.UUID;

public record UserOut(UUID id, String username) {

    public static UserOut from(User user) {
        return new UserOut(user.getId(), user.getUsername());
    }
}
