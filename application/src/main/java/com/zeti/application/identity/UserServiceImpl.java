package com.zeti.application.identity;

import com.zeti.domain.identity.model.entity.User;
import com.zeti.domain.identity.repository.UserRepository;
import com.zeti.domain.identity.service.UserService;
import com.zeti.domain.shared.error.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.time.Clock;

@Service
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final Clock clock;

    public UserServiceImpl(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(email);
    }

    @Override
    @Transactional(readOnly = true)
    public User loadByInternalId(Long id) {
        // 여기서 id는 User의 DB 기본 키임. userPublicId의 UUID가 아니라 DB가 생성한 내부 ID임.
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found")
                );
    }

    @Override
    @Transactional
    public User create(User user) {
        return userRepository.save(user);
    }

    @Override
    @Transactional
    public User recordLogin(User user) {
        user.markLoggedIn(clock.instant());
        return userRepository.save(user);
    }

    @Override
    @Transactional
    public User changePassword(User user, String encodedPassword) {
        user.changePassword(encodedPassword, clock.instant());
        return userRepository.save(user);
    }
}
