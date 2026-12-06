# 정책금융 신청정보 조회 도메인

2026-11-29 승인된 설계. 업무 대상은 정책 주택대출 신청정보이며 실제 상품이나 금융기관 시스템을 재현했다는 의미가 아니다. User·실행 진입점·Clock·파일 로그 등 기초 작성 상태와 별개로, 2026-12-06 현재 신청서·보호정보 DB와 합성 시드는 구현했다. `LoanApplication`의 11개 컬럼 JPA 매핑을 작성하고 Java 21 컴파일·bootJar 빌드를 확인했다. 신청 저장소·조회 API·보호정보 엔티티·시나리오 runner·UBA 연동은 구현 전이며 실제 JPA 조회는 아직 검증하지 않았다.

## 최소 업무 범위

합성 고객이 서버 세션으로 로그인하여 **본인 신청 목록, 신청서 기본·금융정보, 우대자격 정보**를 조회한다. 모든 조회 구역은 검증 principal의 소유권 범위로 제한한다. 목록도 본인 소유만 반환한다. 직원/모집인·조직·복잡한 RBAC, 신청 접수/심사 엔진·금리 계산·대출 실행·송금·증빙파일 업로드는 추가하지 않는다. 신청서와 모의 처리 상태는 승인된 로컬 합성 데이터로 준비했다.

| 정보 | 제안 항목 | 취급 기준 |
|---|---|---|
| 업무 식별·소유권 | 내부 ID, 공개 신청 UUID, ownerUserId, 접수일, 모의 상태 | 공개 UUID는 인가를 대체하지 않음. owner는 서버 principal과 검증 |
| 일반 개인정보를 모사 | 합성 성명·연락처·주소 | 목록 응답 최소화, 필요한 구역에서만 반환 |
| 금융/개인신용정보를 모사 | 합성 연소득·기존 대출잔액·신청금액·모의 한도 | 실제 심사·신용평가 결과가 아님 |
| 고유식별정보를 모사 | TEST-RRN-0001 같은 명백한 테스트 대체값 | 유효한 실제 주민번호를 생성·수집하지 않음. 응답 마스킹을 별도로 설계 |
| 민감정보를 모사 | 합성 장애 여부·우대자격 확인 상태 | 우대자격 확인 목적. 진단 상세·실제 증명서·가족정보는 수집하지 않음 |

모두 실존 인물과 연결되지 않는 합성 데이터다. 법률상 민감정보와 일상적으로 민감한 금융정보를 혼동하지 않는다. 개인정보 보호법 제23조는 건강 등 민감정보를 규정하고, 시행령 제19조의 고유식별정보는 주민등록번호·여권번호·운전면허번호·외국인등록번호다. CI와 userPublicId를 이 법률상 범주로 자동 분류하지 않는다. 실제 서비스의 처리 근거·별도 동의·주민번호 처리 제한 검토를 합성 실습으로 완료했다고 주장하지 않는다.

## 제안 모델과 코드 책임

- DB 관계와 DDL 초안은 [통합 ERD·스키마 작성](database-design.md)을 따른다. 사용자–신청서, 신청서–보호정보, 감사–전달 상태는 물리적 FK와 삭제 RESTRICT를 적용한다. 감사의 가명 주체·대상 키는 업무 테이블에 FK로 연결하지 않는다. 기존 합성 고객 200명에게 신청서 2건씩, 총 400건과 보호정보 400건을 삽입했다. [시드 실행 기록](../scripts/README.md)은 실제 API 동작과 구분한다.
- 인증 계정 User와 신청 업무 LoanApplication을 분리한다. 금융·장애 정보를 User에 추가하지 않는다. 현재 [LoanApplication](../domain/src/main/java/com/zeti/domain/loan/model/entity/LoanApplication.java)은 보호정보를 제외한 신청 테이블만 매핑하며 소유자는 `Long ownerUserId`로 표현한다. DB FK는 유지하고 소유권 조회 조건은 저장소·API 단계에서 연결한다.
- domain/loan에 업무 모델·조회 DTO·서비스/저장소 포트, application/loan에 업무 구현, infrastructure/loan/persistence에 DB 어댑터, bootstrap-app/api/loan에 HTTP·Facade·응답 DTO를 둘 계획이다. 파일·엔티티 분할은 구현 전에 함께 확정한다.
- getOwnedDetail(userId, applicationId)처럼 서버 principal과 공개 신청 ID로 조회 범위를 제한한다. 본인 신청서의 구역 조회도 같은 소유권 검사를 거친다.
- 미존재/타인 소유는 동일한 외부 404와 OBJECT_NOT_FOUND_OR_NOT_OWNED 감사 사유로 처리한다. 서버 오류·일반 경로 404는 이 사유로 바꾸지 않는다.
- User·authVersion·세션/CSRF, 파일 로그, PostgreSQL 감사/전달, UBA 수신·Jev·보고서 경계를 유지한다. 이름만 바꾸는 작업이 아니라 응답 필드·감사 계약·시나리오·검증 사례를 함께 변경하는 설계다.

## 두 시나리오와 표준 근거

1. **유효 계정 악용 후 신청정보 수집 의심**: 이미 확보한 합성 계정으로 로그인한 뒤 본인 권한으로 보이는 신청정보를 집중 조회한다. MITRE T1078을 초기 권한 가정으로 참고하며 자격증명 탈취 과정 자체는 구현하지 않는다. T1213/DET0413의 수집·집중 접근 관측은 고객용 API에 응용하는 참고이고 DB 직접 침입/외부 반출의 증거가 아니다.
2. **타인 신청서 반복 접근 시도**: 다른 합성 사용자의 신청 ID를 알고 있다는 전제에서 객체 인가를 우회하려 시도한다. OWASP API1:2023 BOLA, A01:2025 Broken Access Control, WSTG-ATHZ-04를 직접 참고한다. 인가는 계속 활성화하며 차단된 요청을 취약점 악용 성공이나 유출로 표현하지 않는다.

정상 대조군은 공식 문서가 제공한 완성 데이터셋이 아니라 서비스 흐름에 맞춘 실험 설계다. 상담 전 집중 확인·본인 신청 비교·탭 일괄 새로고침, 계정 전환 후 오래된 탭·여러 탭 복원·동일 링크 재시도를 포함한다. 같은 경로·유사 요청량·거부 횟수와 빠른 정상/느린 공격을 비교한다. 관측이 동일하면 근거 부족이다. 상세는 [시나리오 정본](../../attack-simulation/README.md), 전달 기준은 [감사 설계](audit-event-design.md)를 따른다. 형제 레포가 없으면 설치된 .agents/references/system-design.md의 최소 기준을 사용한다.

## 사실·업무 참고·로컬 가정의 구분

출처 확인일: 2026-11-29. 뉴스의 유출 항목만 참고하며 공개되지 않은 인증 방식·침투 경로를 추정하지 않는다.

| 출처 | 확인한 내용 | 설계에 적용하는 부분 |
|---|---|---|
| [YTN, 2026-10-01 신한은행 사고](https://m.ytn.co.kr/news_view.php?key=202610011649291537&s_mcd=) | 대출 관련 이름·전화번호·연소득·한도, 일부 주민번호·CI 유출 보도 | 보호할 금융 신청정보의 유형. 모집인 시스템을 고객용 실습으로 단순화 |
| [금융보안원, 2026-11-17 공식 공지](https://www.fsec.or.kr/bbs/detail?bbsNo=12146&menuNo=66) | 11월 9일 상시평가 증빙자료와 이름·생년월일·고객ID 유출 | 주변 업무 자료도 보호 대상. 우리 두 시나리오와 동일 수법이라고 단정하지 않음 |
| [한국주택금융공사 상품 안내](https://www.hf.go.kr/ko/sub01/sub01_01_01.do?menuPos=2) | 장애인가구 등 우대금리 제도 | 민감정보를 다룰 업무상 목적의 참고. 해당 기관/사고에서 장애정보 유출을 확인했다는 뜻이 아님 |
| [개인정보 보호법 제23조](https://www.law.go.kr/LSW/lsLinkCommonInfo.do?lsJoLnkSeq=1033813019), [시행령 제19조](https://law.go.kr/lsLinkCommonInfo.do?lsJoLnkSeq=1033203847) | 민감정보·고유식별정보 범주 | 정보 분류와 최소 수집 학습 |
| [OWASP API1:2023](https://api-security.owasp.org/editions/2023/en/0xa1-broken-object-level-authorization/), [A01:2025](https://top10.owasp.org/2025/A01_2025-Broken_Access_Control/) | 객체 식별자 변경과 접근 통제 실패 | 본인/타인 객체별 허용·거부 검증 |
| [WSTG-ATHZ-04 v4.2](https://github.com/OWASP/wstg/blob/v4.2/document/4-Web_Application_Security_Testing/05-Authorization_Testing/04-Testing_for_Insecure_Direct_Object_References.md) | 두 명 이상 사용자와 각자 소유 객체로 인가 검사 | 알려진 합성 ID로 반복 가능한 검증 |
| [MITRE T1078](https://attack.mitre.org/techniques/T1078/), [T1213](https://attack.mitre.org/techniques/T1213/), [DET0413](https://attack.mitre.org/detectionstrategies/DET0413/) | 유효 계정 악용, 저장소 정보 수집, 비정상 접근 관측 | 초기 권한·행동 가정과 관측 설계. technique ID를 사건 확정 판정으로 사용하지 않음 |

이 문서는 자료 조사와 설계 산출물이다. 실제 공격 실행·탐지 성능·법규 준수·금융기관 시스템 재현을 입증하지 않는다.
