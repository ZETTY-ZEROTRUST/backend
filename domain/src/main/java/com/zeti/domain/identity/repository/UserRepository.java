package com.zeti.domain.identity.repository;

import com.zeti.domain.identity.model.entity.User;

import java.util.Optional;

public interface UserRepository {

    User save(User user);

    Optional<User> findById(Long id);

    Optional<User> findByEmail(String email);
}
