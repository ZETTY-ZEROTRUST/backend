package com.zeti.bootstrap.api.identity.controller;

import com.zeti.bootstrap.api.identity.command.SignInRequest;
import com.zeti.bootstrap.api.identity.facade.AuthFacade;
import com.zeti.bootstrap.api.identity.result.CsrfResponse;
import com.zeti.bootstrap.api.identity.result.SessionResponse;
import com.zeti.domain.identity.model.dto.AuthenticatedUserDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1.0/auth")
public class AuthController {

    private final AuthFacade authFacade;

    public AuthController(AuthFacade authFacade) {
        this.authFacade = authFacade;
    }

    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken csrfToken) {
        var response = new CsrfResponse(
                csrfToken.getHeaderName(),
                csrfToken.getToken()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/sign-in")
    public ResponseEntity<SessionResponse> signIn(
            @Valid @RequestBody SignInRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        var authentication = authFacade.signIn(
                request,
                httpRequest,
                httpResponse
        );

        var response = new SessionResponse(
                authentication.getName()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping("/me")
    public ResponseEntity<SessionResponse> me(
            @AuthenticationPrincipal AuthenticatedUserDto principal
            // 현재 요청의 인증 객체에서 principal을 꺼내 해당 매개변수에 전달해라.
    ) {
        var response = new SessionResponse(
                principal.getName()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/sign-out")
    public ResponseEntity<Void> signOut(
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse
    ) {
        authFacade.signOut(httpRequest, httpResponse);

        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Void> handleBadCredentials (
            BadCredentialsException exception
    ) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
