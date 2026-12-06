package com.zeti.infrastructure.identity.persistence;

import com.zeti.domain.identity.model.entity.User;
import com.zeti.domain.identity.repository.UserRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserJpaRepository
        extends JpaRepository<User, Long>,
                UserRepository{
}
