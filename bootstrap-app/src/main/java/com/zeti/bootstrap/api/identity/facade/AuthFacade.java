package com.zeti.bootstrap.api.identity.facade;

import com.zeti.bootstrap.api.identity.command.SignInRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;

import org.springframework.stereotype.Component;

@Component
public class AuthFacade {

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;

    public AuthFacade(
            AuthenticationManager authenticationManager,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SecurityContextRepository securityContextRepository
    ) {
        this.authenticationManager = authenticationManager;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
    }

    public Authentication signIn(
            SignInRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        var authRequest =
                UsernamePasswordAuthenticationToken.unauthenticated(
                        request.email(),
                        request.password()
                );

        var authentication =
                authenticationManager.authenticate(authRequest);


        try {
            sessionAuthenticationStrategy.onAuthentication(
                    authentication,
                    httpRequest,
                    httpResponse
            );  // SecurityConfig.java에서 해당 interface를 CompositeSessionAuthenticationStrategy();로 구현함
                // 로그인 성공 시 세션 ID를 교체하고 기존 CSRF 토큰을 폐기함.

            var context = SecurityContextHolder.createEmptyContext();   // 인증 결과를 담을 SecurityContext를 담음.
            context.setAuthentication(authentication);

            SecurityContextHolder.setContext(context);
            // 현재 요청에서 사용할 인증 정보를 설정함.
            // SecurityContextHolder는 현재 실행 스레드에 인증 정보를 연결함.

            securityContextRepository.saveContext(
                    context,
                    httpRequest,
                    httpResponse
            );      // 다음 요청에서도 사용할 수 있도록 세션에 저장하는데 해당 securityContextRepository는
                    // HttpSessionSecurityContext를 구현한 객체이므로, 인증 정보를 HttpSession에 저장한다.

            return authentication;
        } catch (RuntimeException exception) {
            SecurityContextHolder.clearContext();

            try {
                var session = httpRequest.getSession(false);
                // 기존 세션을 갖고와라. 없으면 새로 만들지 말고 null을 주도록 한다.
                if (session != null) {
                    session.invalidate();
                }
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }

            throw exception;
        }
    }

    public void signOut(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        var authentication =
                SecurityContextHolder.getContext().getAuthentication();
        // 현재 요청에 연결된 인증 객체를 가져옴. (연결 스레드)

        var contextLogoutHandler = new SecurityContextLogoutHandler();
        contextLogoutHandler.setSecurityContextRepository(
                securityContextRepository
        );

        contextLogoutHandler.logout(
                httpRequest,
                httpResponse,
                authentication
        );  // 세션에 저장된 인증 정보를 정리함.

        var cookieLogoutHandler =
                new CookieClearingLogoutHandler("JSESSIONID");
        // 브라우저에는 세션 쿠키를 만료시키도록 응답한다.

        cookieLogoutHandler.logout(
                httpRequest,
                httpResponse,
                authentication
        );
    }
}
