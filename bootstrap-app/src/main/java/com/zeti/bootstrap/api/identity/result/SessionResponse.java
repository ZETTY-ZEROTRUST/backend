package com.zeti.bootstrap.api.identity.result;

public record SessionResponse(
        String loginId
) {
}
// 로그인에 성공한 계정만 반환한다. -> 내부 인증 객체인 Authentication 전체를 응답하면 내부 구조까지 유출될 우려가 있음
// 세션 ID는 JSON에 넣지 않고 세션 관리 기능이 쿠키로 처리한다.