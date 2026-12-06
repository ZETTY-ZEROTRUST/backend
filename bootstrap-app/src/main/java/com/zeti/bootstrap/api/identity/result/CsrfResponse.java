package com.zeti.bootstrap.api.identity.result;

public record CsrfResponse(
        String headerName,
        String token
) {
    @Override
    public String toString() {
        return "CsrfResponse[token=REDACTED]";
    }   // 객체로 문자열로 출력할 때 토큰이 노출되지 않도록
        // Object 객체의 toString() 메서드를 overriding함.
}
