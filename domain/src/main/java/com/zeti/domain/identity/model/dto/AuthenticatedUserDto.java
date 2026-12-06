package com.zeti.domain.identity.model.dto;

import java.io.Serializable;
import java.security.Principal;
import java.util.Set;

public record AuthenticatedUserDto (
    Long userId,
    String loginId,
    long authVersion,
    Set<String> authorities
) implements Serializable, Principal {

    private static final long serialVersionUID = 1L;

    public AuthenticatedUserDto {
        authorities = authorities == null ? Set.of() : Set.copyOf(authorities);
    }

    @Override
    public String getName() {
        return loginId;
    }
}
