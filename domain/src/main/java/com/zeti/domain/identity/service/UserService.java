package com.zeti.domain.identity.service;

import com.zeti.domain.identity.model.entity.User;

import java.util.Optional;

public interface UserService {

    Optional<User> findByEmail(String email);

    User loadByInternalId(Long id);

    User create(User user);

    User recordLogin(User user);

    User changePassword(User user, String encodedPassword);
}
