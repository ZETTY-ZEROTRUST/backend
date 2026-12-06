package com.zeti.bootstrap.security;

import com.zeti.domain.identity.model.dto.AuthenticatedUserDto;
import com.zeti.domain.identity.service.UserService;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
public class SessionLoginAuthenticationProvider implements AuthenticationProvider{

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;

    public SessionLoginAuthenticationProvider(
            UserService userService,
            PasswordEncoder passwordEncoder
    ) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Override // supports()는 "내가 어떤 인증 요청을 처리할 수 있는가"를 알려줌.
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
    // 즉, 해당 코드는 내가 할당받은 Class 객체가 UsernamePasswordAuthenticationToken이거나 그 자식 타입인가?
    // 그렇다면 내가 처리할 수 있다.는 것을 의미한다.

    @Override
    public Authentication authenticate(Authentication authentication) {
        String loginId = authentication.getName();
        String rawPassword = authentication.getCredentials() == null ? "" : authentication.getCredentials().toString();

        var foundUser = userService.findByEmail(loginId);   // type이 Optional<User>로 조회 결과가 있을 수도, 없을 수도 있음.

        String storedHash = foundUser.map(user -> user.getPasswordHash()).orElse(dummyPasswordHash);

        boolean passwordMatches = passwordEncoder.matches(rawPassword, storedHash);

        if (foundUser.isEmpty() || !passwordMatches) {
            throw new BadCredentialsException("Invalid credentials");
        }

        var user = foundUser.get();     // 위 코드에서 한 번 거르기 때문에 해당 user 객체는 무조건 조회한 사용자 객체임

        if (!"active".equals(user.getStatus())) {
            throw new BadCredentialsException("Invalid credentials");
        }

        var principal = new AuthenticatedUserDto(
                user.getId(),
                user.getEmail(),
                user.getAuthVersion(),
                Set.of()
        );

        return UsernamePasswordAuthenticationToken.authenticated(
                principal,
                null,
                List.of()
        );
    }

}
