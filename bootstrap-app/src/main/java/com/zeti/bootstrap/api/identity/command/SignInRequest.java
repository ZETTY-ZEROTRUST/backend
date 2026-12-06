package com.zeti.bootstrap.api.identity.command;

import jakarta.validation.constraints.NotBlank;


public record SignInRequest(
        @NotBlank String email,
        @NotBlank String password)
{

    @Override
    public String toString() {
        return "SignInRequest[credentials=REDACTED]";
    }
}
