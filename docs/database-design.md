# Backend 통합 ERD와 스키마 작성 가이드

이 문서는 목표 설계와 단계별 실제 적용 상태를 함께 기록한다. 2026-12-06 현재 users 200명과 신청서·보호정보 각 400건을 로컬 PostgreSQL에 저장·검증했다. 감사·전달 테이블은 여전히 DDL 초안이다. `LoanApplication`의 JPA 컬럼 매핑은 작성·컴파일했고 보호정보 엔티티·신청 조회 API·실제 JPA 조회 검증은 후속 단계다. 업무 정본은 [정책금융 도메인](policy-finance-domain.md), 이벤트 의미와 재처리는 [감사·전달 계약](audit-event-design.md)을 따른다.

## 선택한 참조 정책

사용자–신청서, 신청서–보호정보, 감사 이벤트–전달 상태에 **물리적 외래키(FK)** 를 적용한다. 존재하지 않는 부모를 가리키는 저장과 참조 중인 부모의 삭제를 PostgreSQL에서도 거부한다. FK는 객체 인가를 대체하지 않는다. 신청서 조회는 검증된 principal의 사용자 ID와 신청 공개 UUID를 함께 조건으로 사용한다.

`trust-chain-server/db/ddl/schema.sql`의 정수 내부 PK·공개 UUID·인증/업무/감사 분리·수동 DDL 관리를 참고한다. 원본은 세션 테이블 일부를 제외하면 주로 논리적 참조를 사용하지만, ZETTY는 작은 단일 backend에서 데이터 정합성을 우선하여 위 관계에 물리적 FK를 사용한다. 원본의 월별 감사 파티션·복합 PK·조직/RBAC 전체는 가져오지 않는다. 원본은 읽기 전용이다.

## 통합 ERD

범위는 `zetty_backend` DB의 업무 3개 + 감사/전달 2개 테이블이다. `PK`는 기본키, `UK`는 고유 제약, `FK`는 실제 외래키다. 관계선의 선택적 자식(`0..N`, `0..1`)은 부모만 먼저 존재할 수 있음을 뜻한다. 자식이 있으면 해당 부모는 반드시 존재한다.

![PostgreSQL 물리 데이터 모델](architecture/database/backend-physical-model.png)

[확대 가능한 SVG](architecture/database/backend-physical-model.svg) · [PlantUML 원본](architecture/database/backend-physical-model.puml)

도면은 위 문서의 DDL 초안에 있는 5개 테이블·48개 컬럼에서 작성했다. 실제 DB를 역공학한 결과가 아니다. 각 행에 PostgreSQL 자료형·PK/FK/UK·NN/NULL을 표시하며 CHECK·DEFAULT·인덱스·권한은 아래 DDL과 설명을 함께 읽는다. 색상은 PK 빨강, FK/UK 파랑이며 PK와 FK가 겹치면 빨강이다.


`audit_events`의 `actor_key`·`resource_key`는 업무 테이블의 PK가 아니라 가명 식별자이므로 사용자·신청서와 FK로 연결하지 않는다. 이 때문에 통합 ERD 안에서도 업무 관계와 감사 관계는 별개로 표현한다.

## 신청서 ERD와 IDOR 방지를 위한 설계 근거

2026-12-06 작성. 아래는 실제 DDL의 업무 테이블 3개에서 관계와 보호 범위를 설명하는 주요 컬럼만 발췌한 Mermaid ERD다. 감사 테이블·전체 컬럼·NOT NULL·CHECK·인덱스는 생략했으므로 전체 명세는 아래 DDL을 따른다. PK는 기본키, FK는 외래키, UK는 고유 제약이다.

```mermaid
erDiagram
    users ||..o{ loan_applications : "users.id = owner_user_id"
    loan_applications ||--o| loan_protected_details : "loan_applications.id = application_id"

    users {
        BIGINT id PK
        UUID user_public_id UK
        VARCHAR email UK
    }

    loan_applications {
        BIGINT id PK
        UUID application_public_id UK
        BIGINT owner_user_id FK
        VARCHAR application_status
        BIGINT annual_income
        BIGINT existing_loan_balance
        BIGINT requested_amount
        BIGINT estimated_limit
    }

    loan_protected_details {
        BIGINT application_id PK, FK
        BYTEA basic_info_ciphertext
        BYTEA identifier_ciphertext
        BYTEA eligibility_ciphertext
        VARCHAR encryption_key_version
    }
```

### 관계와 기호를 읽는 방법

- `users ||..o{ loan_applications`: 사용자 한 명은 신청서를 0건 이상 보유할 수 있고, 신청서 한 건에는 정확히 한 명의 소유자가 있다. `owner_user_id NOT NULL`과 FK가 이를 뒷받침한다.
- `loan_applications ||--o| loan_protected_details`: 신청서 한 건에는 보호정보가 0개 또는 1개이고, 보호정보 한 건에는 정확히 하나의 부모 신청서가 있다. `application_id`는 부모의 내부 `id`를 그대로 쓰는 PK 겸 FK다. 추가 UNIQUE는 필요 없다.
- 선 왼쪽 기호는 **오른쪽 행 하나에 연결되는 왼쪽 행 수**, 오른쪽 기호는 **왼쪽 행 하나에 연결되는 오른쪽 행 수**를 나타낸다. 라벨은 컬럼 연결 설명이며 요청이 흐르는 방향이 아니다.
- 물리 모델의 키 관계를 표현하기 위해 사용자–신청서는 `..` 점선(부모 키가 자식 PK에 포함되지 않는 비식별 관계), 신청서–보호정보는 `--` 실선(부모 키가 자식 PK인 식별 관계)으로 표시했다. 두 선 모두 실제 FK가 있다. 식별/비식별과 필수/선택은 서로 다른 구분이다. [Mermaid ER 문법](https://mermaid.js.org/syntax/entityRelationshipDiagram.html)

`0..1`은 **DB 제약이 허용하는 개수**다. 현재 시드는 신청서와 보호정보를 같은 트랜잭션에 저장해 400건 모두 보호행을 갖는다. 보호정보를 나중에 입력하는 업무 흐름이 구현됐다는 의미는 아니다. 완성 신청서의 필수 보호행이 누락되면 정상적인 빈 보호정보로 취급하지 않도록 후속 조회에서 검증한다.

### 1. owner_user_id: 인가 판단에 필요한 소유 관계를 명시

`user_id`도 기술적으로 사용할 수 있지만 `owner_user_id`는 신청서의 소유자를 나타낸다는 의도를 명확히 한다. 컬럼 이름이나 FK 자체가 IDOR를 차단하는 것은 아니다. FK는 소유자가 존재하는지 검사하며, 요청자가 그 소유자인지는 서버가 검사해야 한다.

예를 들어 사용자 A가 B의 신청 UUID를 알아도, 서버에서 검증한 현재 로그인 사용자의 내부 ID를 함께 조건으로 넣으면 B의 신청서는 A의 조회 범위에 포함되지 않는다. 다음 SQL은 후속 조회 구현의 조건을 설명하는 예시이며 실행된 API 코드가 아니다.

```sql
SELECT a.id, a.application_public_id, a.application_status
FROM public.loan_applications a
WHERE a.application_public_id = :applicationPublicId
  AND a.owner_user_id = :authenticatedUserId;
```

`authenticatedUserId`는 요청 body·query의 임의 userId가 아니라 검증된 세션 principal에서 가져온다. 목록·기본·금융·우대정보 등 각 조회 경로에 같은 소유권 범위를 적용한다. 현재 고객 본인 조회 정책에는 이 소유 관계를 사용하며, 이후 다른 업무 권한을 추가한다면 해당 정책도 함께 검사해야 한다.

OWASP는 식별자를 바꿔 타인의 객체에 접근할 수 있는 IDOR를 객체별 접근 통제 누락과 연결한다. API1:2023 BOLA도 정수·UUID 등 식별자의 형태에 관계없이 요청자가 해당 객체에 수행할 작업을 허용받았는지 검증하도록 한다. [OWASP IDOR 예방 지침](https://cheatsheetseries.owasp.org/cheatsheets/Insecure_Direct_Object_Reference_Prevention_Cheat_Sheet.html), [OWASP API1:2023 BOLA](https://api-security.owasp.org/editions/2023/en/0xa1-broken-object-level-authorization/)

### 2. 내부 PK와 공개 UUID: 외부 식별과 DB 연결을 구분

DB의 FK 연결은 `users.id → loan_applications.owner_user_id`, `loan_applications.id → loan_protected_details.application_id`로 구성한다. API에서는 신청서를 지정하는 값으로 `application_public_id`를 사용한다. 이 UUID는 DB 접속 계정·인증 토큰·비밀키가 아니다.

추측하기 어려운 공개 식별자는 `/applications/1`, `/applications/2`처럼 번호를 증가시키는 열거를 어렵게 하는 보조 수단이다. 하지만 다른 경로로 UUID를 알게 된 사람도 있으므로, UUID를 알고 있다는 사실만으로 조회를 허용하지 않는다. OWASP도 복잡한 식별자를 추가 방어로 설명하며 객체별 인가를 요구한다. [OWASP 식별자 복잡성과 인가](https://cheatsheetseries.owasp.org/cheatsheets/Insecure_Direct_Object_Reference_Prevention_Cheat_Sheet.html#identifier-complexity)

현재 시드의 UUIDv5는 고정 namespace·이메일·신청 순번으로 재현한다. 생성 규칙과 입력을 알면 계산할 수 있으므로 추측 불가능성을 검증한 값이 아니다. 실제 신규 발급 정책은 생성 기능 구현 단계의 선택 사항이다. 내부 숫자 PK를 쓰는 것 자체가 IDOR 취약점이라는 뜻도 아니다.

### 3. 보호정보 분리: 필요한 데이터만 읽고 반환하기 위한 경계

실제 저장 구분은 다음과 같다. 여기서 보호정보는 법률상 민감정보만을 뜻하지 않는다.

| 저장 위치 | 실제 항목 | 현재 보호 방식 |
|---|---|---|
| loan_applications | 연소득·기존 대출잔액·신청금액·모의 한도 | 합성값을 BIGINT 평문으로 저장 |
| basic_info_ciphertext | 신청 당시 합성 이름·연락처·주소 | JSON을 AES-256-GCM으로 암호화 |
| identifier_ciphertext | TEST-RRN 식별번호 대체값 | JSON을 AES-256-GCM으로 암호화. 실제 주민번호 없음 |
| eligibility_ciphertext | 합성 장애 여부·우대자격 확인 상태 | JSON을 AES-256-GCM으로 암호화 |

계좌번호·담보 상세는 현재 스키마에 없다. 실제 건강정보와 고유식별정보의 법적 구분은 아래 법령 절을 따른다.

목록에서 신청 테이블만 읽으면 보호정보를 자동으로 함께 읽을 필요가 없다. 현재 `LoanApplication`에도 보호정보 연관관계가 없다. 다만 `SELECT * FROM loan_applications`는 여전히 소득 등 금융정보를 읽으므로, 목록 구현에서는 필요한 컬럼·응답 DTO를 선택해야 한다. 테이블 분리는 모든 개인정보 노출을 막는 장치가 아니다.

분리한 구조는 구역별 조회·복호화·마스킹·권한 정책을 적용하기 쉽게 하지만 이를 자동으로 적용하지 않는다. 현재 암호화는 시드 도구의 필드별 처리이며, 상세정보에 별도의 높은 역할이나 추가 인증을 요구하는 정책은 구현하지 않았다. 본인 소유권을 확인한 뒤 업무에 필요한 구역만 복호화·반환하는 것이 후속 구현 목표다. 마스킹과 응답 최소화도 별도 코드가 필요하다.

### 4. 보호정보가 사용자 대신 신청서에 연결되는 이유

사용자는 로그인 계정이고 신청서는 특정 시점의 업무 기록이다. 같은 사용자가 신청할 때마다 연락처·주소·우대자격 등이 달라질 수 있으므로 신청 당시 값을 각 신청서에 보관한다. 금융정보도 같은 이유로 신청서에 두지만, 현재는 별도 보호정보 테이블이 아니라 `loan_applications` 컬럼에 있다.

인가 기준은 다음 순서로 이어진다.

1. 서버가 현재 세션의 인증 주체와 계정 유효성을 검증한다.
2. 요청받은 공개 UUID와 인증된 사용자 ID로 소유 신청서를 조회한다.
3. 조회가 허용된 신청서의 **내부 id**로 연결된 보호정보를 읽는다. 브라우저가 보내는 별도의 내부 application_id를 신뢰하지 않는다.
4. 필요한 구역만 복호화하고 응답 정책에 따라 마스킹한다. 허용되지 않은 신청서의 보호정보는 반환하지 않는다.

FK 연결과 인가 검사 순서는 다른 개념이다. 보호정보만 직접 조회하는 별도 경로를 추가하더라도 소유 신청서 조건을 거쳐야 하며, 단순히 application_id가 존재하는지만 확인해서는 안 된다.

### 설계 이유를 설명할 때의 표현과 후속 검증

> 신청서의 소유 관계를 DB에 명시하고, 세션에서 확인한 사용자 ID와 공개 신청 UUID를 함께 조건으로 사용하는 조회를 설계했다. 내부 PK와 공개 ID를 구분하고 보호정보를 신청서별로 분리·암호화해 노출 범위를 줄였다. FK는 참조 무결성을, 객체별 소유권 검사는 IDOR 방지를 담당하도록 역할을 구분했다.

이는 현재 **설계 의도**의 설명이다. 테이블·시드·암호화 및 신청 엔티티 매핑은 작성됐지만 저장소 인터페이스는 학습 작성 중이고, 신청 조회 API의 인가 동작은 아직 구현·검증하지 않았다. “DB 설계만으로 IDOR 방지 완료”라고 기록하지 않는다.

후속 HTTP 검증에서는 A/B 계정과 각자의 알려진 UUID를 사용하여 본인 목록·구역 조회 허용, 타인·미존재 대상의 동일한 외부 404 처리, 거부 시 보호 본문 미반환을 확인한다. 계정 전환 후 오래된 링크처럼 정상 의도의 요청도 권한이 없으면 거부해야 한다. 개인정보 원문을 보내지 않는 감사·UBA를 통해 반복된 거부나 허용 범위 내 집중 조회를 관측하는 것은 그다음 단계다. 차단된 시도를 실제 정보 유출로 표현하지 않는다.

## 관계선 읽는 법

이 도면은 Crow's Foot(까마귀발) 표기를 사용한다. 관계선은 요청이나 데이터가 이동하는 화살표가 아니다. **반대편 행 하나에 대해 이쪽에 몇 행까지 연결될 수 있는지**를 선 끝에서 읽는다. 선 위 `owner_user_id → users.id` 같은 글자의 화살표만 참조 컬럼 방향을 설명한다.

| 끝 기호 | 허용 개수 | 의미 |
|---|---|---|
| `\|\|` | 1..1 | 정확히 하나, 필수 |
| `o\|` | 0..1 | 없거나 하나 |
| `o{` | 0..N | 없거나 여러 개 |
| `\|{` | 1..N | 적어도 하나, 여러 개 가능 |

원 `o`는 최소 0, 막대는 1, 세 갈래 갈퀴는 여러 개를 뜻한다. 도구나 선의 좌우 방향에 따라 기호가 뒤집혀 보일 수 있으므로 모양의 의미로 읽는다. 표의 `|` 기호는 막대이며 Markdown 표에서는 구분자와 충돌하지 않도록 이스케이프한다.

### users와 loan_applications: 1 대 다

```text
users || ····· o{ loan_applications
```

- users 한 행에서 보면 신청서는 0개 이상이다. 회원가입만 하고 신청하지 않은 사람도 존재할 수 있다.
- 신청서 한 행에서 보면 소유 사용자는 정확히 1명이다.
- `owner_user_id NOT NULL`이 미지정을 막고, FK가 없는 사용자 ID를 막는다.
- owner_user_id는 UNIQUE가 아니므로 여러 신청서가 같은 사용자를 참조할 수 있다.
- 신청서에는 자체 PK인 id가 있으므로 **비식별 관계(점선)** 다. 점선도 실제 FK를 뜻하며 논리 참조라는 뜻이 아니다.

예: users.id=10에 신청서 id=101과 102가 연결될 수 있다. 두 신청서의 owner_user_id가 모두 10이어도 정상이다.

### loan_applications와 loan_protected_details: 1 대 0 또는 1

```text
loan_applications || ───── o| loan_protected_details
```

- 신청서 한 행에는 보호정보가 없거나 한 행 있다. 정상적으로 조회 가능한 완성 신청서는 애플리케이션에서 보호정보 존재도 검증한다.
- 보호정보 한 행은 정확히 하나의 신청서를 참조한다.
- application_id의 FK가 부모 존재를 보장하고, 같은 컬럼의 PK가 신청서별 중복 보호정보를 막는다.
- 부모 키가 자식 PK 전체를 구성하므로 **식별 관계(실선)** 다. application_id에 IDENTITY로 새 번호를 생성하지 않는다.

예: 신청서 id=101의 보호정보는 application_id=101이다. application_id=101인 보호정보를 두 번째로 저장하면 PK 중복으로 거부된다. FK와 PK만으로 모든 신청서에 보호정보가 반드시 존재하도록 강제되는 것은 아니다.

### audit_events와 audit_delivery: 1 대 0 또는 1

감사 event_id가 전달 상태의 PK이자 FK이므로 식별 관계(실선)다. 한 감사 이벤트의 재시도는 같은 전달 상태 행을 갱신하고 attempt_count를 증가시키며, 같은 event_id의 상태 행을 여러 개 만들지 않는다. 각 시도 이력을 모두 보관하는 별도 테이블을 의미하지 않는다.

전달 대상 이벤트를 최초 저장할 때는 두 행을 같은 트랜잭션에 저장하지만, 전달 상태만 보관 정책에 따라 정리한 뒤에는 감사 원본만 남을 수 있다. 그러므로 DB의 허용 관계는 1:0..1이다.

### PK·FK와 NULL은 다른 축이다

- PK: 해당 테이블의 행을 식별한다. 중복과 NULL을 허용하지 않는다.
- FK: 지정한 부모 키와의 참조 관계를 검사한다. NULL 허용 여부는 별도 컬럼 제약이다.
- UK: 값의 중복을 제한한다. 도면의 사용자 공개 UUID·이메일·신청 공개 UUID는 NOT NULL도 함께 적용한다.
- NN: NOT NULL. NULL 허용 컬럼과 구분한다.
- 식별/비식별은 부모 키가 자식 PK에 포함되는지의 구분이다. 필수/선택이나 1:N과는 별개의 기준이다. 이 도면은 실선/점선으로 식별 여부를 구분하지만 도구마다 표기 관례를 확인해야 한다.

## 물리적 FK를 선택한 이유와 참조 무결성

참조 무결성은 자식의 참조값이 허용된 부모 키와 일치하도록 유지하는 성질이다. FK가 NULL을 허용하면 NULL은 일반적으로 부모 존재 검사를 통과하므로, 우리 세 관계는 NOT NULL 또는 PK로 NULL도 금지한다. FK의 참조 대상은 PK/UNIQUE 등 PostgreSQL이 허용하는 고유 키여야 하며 여기서는 모두 부모 PK다.

### 선택 이유

1. 사용자 없이 신청서만 남거나, 신청서 없이 보호정보만 남는 상태는 현재 업무에서 유효하지 않다.
2. Java뿐 아니라 seed, 수동 SQL, 향후 다른 저장 경로도 같은 관계 규칙을 지켜야 한다. 앱에서만 검사하면 우회 경로가 생긴다.
3. 단일 backend와 하나의 업무 DB 안에서 관계를 관리하므로, 별도 서비스/샤딩 경계를 넘는 FK가 아니다. 현재 규모에서 무결성을 DB에 맡기는 이점이 크다.
4. 삭제가 연쇄되는 것을 피하고 보유기간과 승인된 범위를 확인하도록 RESTRICT를 선택했다. FK 자체가 법률의 보관기간이나 파기 의무를 결정하지는 않는다.

200명·400건이라는 수치가 FK의 성능을 검증한 근거는 아니다. FK에는 검사 비용과 잠금 대기가 있을 수 있다. 부모 PK 인덱스와 필요한 자식 인덱스를 사용하고 실제 성능은 별도 측정한다. FK는 항상 필수/금지라는 보편 규칙이 아니라 이 프로젝트의 데이터 관계에 맞춘 선택이다.

### DB가 검사하는 지점

| 수행 작업 | FK와 관련 제약의 검사 | 결과 예시 |
|---|---|---|
| 신청서 INSERT | owner_user_id에 해당하는 users.id 존재 여부 | 사용자 999가 없으면 거부 |
| 신청서 owner_user_id UPDATE | 새 사용자 키 존재 여부 | 존재하는 사용자로만 변경 가능. 변경 권한은 앱이 따로 검사 |
| 참조 중인 users DELETE | ON DELETE RESTRICT | 자식 신청서가 남아 있으면 거부 |
| 참조 중인 users.id UPDATE | ON UPDATE NO ACTION(DDL 기본값) | 참조가 깨지는 키 변경 거부. 내부 PK는 업무상 변경하지 않음 |
| 보호정보 중복 INSERT | PK의 고유성 | 같은 application_id의 두 번째 행 거부 |

PostgreSQL이 참조 무결성 검사와 필요한 잠금 처리를 수행하므로, 다른 트랜잭션이 부모를 동시에 삭제하는 경우에도 고아 참조가 커밋되지 않도록 조정한다. 실행 순서에 따라 대기하거나 제약 위반으로 실패할 수 있으며, 동시에 요청한 모든 작업이 성공한다는 의미는 아니다. 앱은 실패를 처리하고 해당 트랜잭션을 롤백해야 한다.

앱에서 `사용자 존재 조회 → 신청서 저장`만 수행하면 두 작업 사이에 다른 트랜잭션이 사용자를 삭제할 수 있다. FK는 저장·부모 변경 시점에 DB가 관계를 지키게 한다. 그렇다고 존재 조회나 상태 검증이 불필요해지는 것은 아니다. FK 오류의 상세 테이블명·SQL을 HTTP 응답에 그대로 노출하지 않는다.

현재 초안은 지연 제약을 선언하지 않아 기본적으로 즉시 검사한다. 자식만 먼저 넣고 마지막에 부모를 만들면 된다고 가정하지 않는다. 부모 → 자식 순으로 저장하고 삭제는 정한 정책에 따라 자식 → 부모 순서로 수행한다.

### FK가 보장하지 않는 것

- **인가:** A가 B의 신청서를 조회해도 부모 B는 존재하므로 FK 위반이 아니다. principal 기반 객체 인가는 필수다.
- **업무 상태:** 정지 계정의 신청 가능 여부, 신청 상태 전이, 금액 규칙은 FK가 판단하지 않는다. 상태 검증·CHECK·서비스 규칙으로 처리한다.
- **자식의 필수 존재:** 부모 FK는 부모마다 자식이 반드시 한 개 있도록 강제하지 않는다. 필수 보호정보와 감사/전달 원자성은 애플리케이션 트랜잭션으로 보완한다.
- **개인정보 보호:** 암호화·마스킹·감사 원본 변경 제한·보관기간은 별도 설계다.
- **분산 정합성:** backend와 UBA의 HTTP 수신·재전송·중복 제거는 FK가 해결하지 않는다.

면접에서는 "신청서 소유 관계와 보호정보의 고아 데이터를 막기 위해 FK를 설계했고, 객체 인가는 별도로 검증하도록 했다"고 설명한다. 실제 FK 거부·동시성·인가 테스트를 수행한 뒤 그 결과를 구현 증거로 추가한다. 신청서 저장·암호화 검증은 아래 실행 기록을 따르며 HTTP 객체 인가는 아직 검증하지 않았다.

## 테이블별 책임과 삭제

| 테이블/관계 | 책임 | 참조·삭제 기준 |
|---|---|---|
| users | 인증 계정. 금융·장애 정보를 넣지 않음 | 신청서가 남아 있으면 사용자 삭제 거부 |
| loan_applications.owner_user_id | 신청 소유자와 신청 당시 금융정보 | users.id 참조. 공개 UUID를 알아도 타인 조회 불가 |
| loan_protected_details.application_id | 신청 당시 기본·식별·우대정보의 암호문 | 신청서 PK를 자신의 PK로도 사용하여 신청서당 최대 한 행. 보호정보가 있으면 신청서 삭제 거부 |
| audit_events | 로그인·조회 성공/거부 등 관측 사실 | actor/resource는 가명 키이므로 업무 테이블과 FK로 연결하지 않음. 미인증 로그인 실패나 존재하지 않는 대상 요청도 기록 가능 |
| audit_delivery.event_id | UBA 전달 대기·시도·수신 확인 상태 | audit_events.event_id 참조. 상태 행이 남아 있으면 감사 원본 삭제 거부 |

모든 FK는 우선 `ON DELETE RESTRICT`를 사용하고 삭제 연쇄를 두지 않는다. 데이터 보유 근거를 확인한 관리 작업이 보호정보 → 신청서 → 사용자 순으로, 필요한 범위를 한 트랜잭션에서 삭제한다. 앱 실행 계정에는 현재 삭제 기능에 필요하지 않은 DELETE 권한을 주지 않는다. 회원 상태 변경은 물리 삭제와 별개다.

감사 보관 만료 정리도 별도 권한으로 전달 상태 → 원본 순으로 처리하며 미전달 작업의 처리 방침을 먼저 확정한다. ACK나 회원 탈퇴는 감사 원본 삭제 조건이 아니다. 전달 상태만 먼저 정리한 감사는 부모만 남을 수 있다. UBA 저장소의 보관·정리 역시 독립 정책이다.

FK가 보장하는 것은 부모의 존재다. 계정 활성 상태·신청서 조회 권한·조회 가능한 신청서에 보호정보가 반드시 있다는 규칙은 애플리케이션이 검증한다. 필수 보호정보 누락은 정상적인 빈 응답으로 숨기지 않는다. 신청서와 보호정보, 전달 대상 감사와 전달 대기는 각각 같은 트랜잭션에서 저장한다.

UBA 수신 이벤트·분석 작업·보고서는 별도 `zetty_uba` DB 설계 대상이며 이 ERD에 포함하지 않는다. DB 간 FK나 UBA의 업무 DB 직접 조회를 추가하지 않는다. 세션 저장소는 기존 목표인 Redis이며 원본 JDBC 세션 테이블을 복사하지 않는다.

## schema.sql 작성 순서

작성 위치는 `backend/db/ddl/schema.sql`이다. 계정 생성은 별도 `backend/db/init/01_init_roles.sql`, 합성 데이터 삽입은 [로컬 시드 도구](../scripts/README.md)로 분리한다. users와 신청서·보호정보 DDL은 적용했고 감사·전달 DDL은 미적용이다.

1. 현재 User.java와 일치하는 users를 먼저 작성하고 DB 연결·Hibernate validate를 확인한다.
2. loan_applications와 loan_protected_details 및 로컬 시드를 추가했다. AES-GCM 봉투·로컬 키 형식은 시드 도구에 구현했으며 `LoanApplication` 매핑은 작성했고 보호정보 엔티티·JPA BYTEA 매핑은 후속 단계다.
3. 감사 단계에서 audit_events, 전달 단계에서 audit_delivery와 작업 상태 전이 검증을 추가한다.
4. 각 단계에서 필요한 인덱스·계정 권한을 함께 적용한다. 실제 entity/DTO/worker가 없는 상태를 구현 완료라고 보고하지 않는다.

### 1. users — 적용된 DDL

```sql
CREATE TABLE IF NOT EXISTS public.users (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_public_id UUID NOT NULL UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(255),
    status VARCHAR(30) NOT NULL,
    auth_version BIGINT NOT NULL CHECK (auth_version >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    last_login_at TIMESTAMPTZ
);
```

User는 부모 테이블이므로 아직 FK가 없다. UUID·status·auth_version·시각은 Java 생성자가 제공한다. IDENTITY는 DB가 내부 ID를 발급하며 번호의 무결번은 보장하지 않는다. email의 UNIQUE가 고유 인덱스를 만들므로 동일 인덱스를 별도로 중복 생성하지 않는다. 이메일 대소문자 정규화 정책은 인증 구현 단계에서 별도로 결정한다.

### 2. 신청서·보호정보 — 적용된 DDL

금액은 원 단위 정수다. 금융정보 컬럼은 합성값이며 현재 이 금융 금액 컬럼에는 필드 암호화를 적용하지 않는다. 보호 대상 확대와 실제 운영 전송·저장 보호는 별도 검토 대상이며 금융기관의 법규 준수 완료를 뜻하지 않는다. 추정 한도는 아직 산출되지 않을 수 있으므로 NULL을 허용하고 0과 구분한다.

```sql
CREATE TABLE IF NOT EXISTS public.loan_applications (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_public_id UUID NOT NULL UNIQUE,
    owner_user_id BIGINT NOT NULL,
    application_status VARCHAR(30) NOT NULL,
    annual_income BIGINT NOT NULL CHECK (annual_income >= 0),
    existing_loan_balance BIGINT NOT NULL CHECK (existing_loan_balance >= 0),
    requested_amount BIGINT NOT NULL CHECK (requested_amount > 0),
    estimated_limit BIGINT CHECK (estimated_limit >= 0),
    submitted_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_loan_applications_owner
        FOREIGN KEY (owner_user_id)
        REFERENCES public.users(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_loan_applications_owner_submitted
    ON public.loan_applications(owner_user_id, submitted_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS public.loan_protected_details (
    application_id BIGINT PRIMARY KEY,
    basic_info_ciphertext BYTEA NOT NULL,
    identifier_ciphertext BYTEA NOT NULL,
    eligibility_ciphertext BYTEA NOT NULL,
    encryption_key_version VARCHAR(50) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_loan_protected_details_application
        FOREIGN KEY (application_id)
        REFERENCES public.loan_applications(id) ON DELETE RESTRICT
);
```

`application_id`는 새 ID를 발급하지 않고 부모의 ID를 사용한다. PK가 중복 보호정보를 막고 FK가 없는 신청서의 보호정보 저장을 막는다. 별도의 동일 컬럼 인덱스는 불필요하다. PostgreSQL은 FK 자식 컬럼의 인덱스를 자동 생성하지 않으므로 owner_user_id는 본인 목록 쿼리와 부모 삭제 검사에 맞춰 인덱스를 둔다.

기본 암호문에는 합성 신청인 성명·연락처·주소, 식별 암호문에는 TEST-RRN 대체값, 우대 암호문에는 합성 장애 여부·확인 상태를 담는다. 암호문 봉투에는 버전·nonce·인증 태그 등 선택한 방식에 필요한 정보가 포함되어야 한다. key_version은 실제 키가 아니다. 로컬 시드의 AES-256-GCM 봉투·AAD·키 로딩 형식은 [스크립트 문서](../scripts/README.md)에 명시했다. display_name과 신청 당시 성명은 용도가 다르다.

### 신청서 컬럼 읽기

| loan_applications 컬럼 | 의미와 필요한 이유 |
|---|---|
| id | DB 내부 PK. IDENTITY가 번호를 발급하며 보호정보와 연결할 때 사용한다. |
| application_public_id | 외부 요청에 사용할 신청 UUID. 내부 연번 노출을 줄이지만 소유권 검사를 대신하지 않는다. |
| owner_user_id | 신청 소유자의 users.id를 가리키는 FK. 같은 사용자가 여러 신청서를 보유할 수 있다. |
| application_status | 신청 처리 상태. 시드의 상태는 모의값이며 실제 심사 엔진의 처리 결과가 아니다. |
| annual_income | 신청 당시 연소득, 원 단위. 음수를 허용하지 않는다. |
| existing_loan_balance | 신청 당시 기존 대출잔액, 원 단위. 0은 기존 잔액이 없다는 뜻이다. |
| requested_amount | 신청한 대출금액, 원 단위. 0 이하를 허용하지 않는다. |
| estimated_limit | 모의 추정 한도, 원 단위. NULL은 미산출, 0은 산출했지만 한도가 없는 상태를 표현한다. |
| submitted_at | 업무상 신청 접수 시각. DB에 행을 넣은 시각과 다를 수 있다. |
| created_at | 이 신청 데이터의 생성 시각. |
| updated_at | 이 신청 데이터의 마지막 변경 시각. DB가 자동 갱신하지 않으므로 쓰기 코드가 관리해야 한다. |

| loan_protected_details 컬럼 | 의미와 필요한 이유 |
|---|---|
| application_id | 부모 신청서 id를 그대로 사용하는 PK 겸 FK. 부모 없는 보호정보와 한 신청서의 중복 보호정보를 막는다. |
| basic_info_ciphertext | 신청 당시 합성 이름·연락처·주소 JSON을 암호화한 BYTEA. |
| identifier_ciphertext | TEST-RRN 대체값 JSON을 암호화한 BYTEA. 실제 주민번호는 생성하지 않는다. |
| eligibility_ciphertext | 합성 장애 여부·우대자격 확인 상태 JSON을 암호화한 BYTEA. |
| encryption_key_version | 어떤 키를 사용할지 구분하는 공개 버전 문자열. 실제 비밀키가 아니다. |
| updated_at | 보호정보의 마지막 변경 시각. 신청서의 금융정보 변경 시각과 독립적으로 관리할 수 있다. |

TIMESTAMPTZ는 시점을 저장하며 조회 시 세션 시간대에 맞춰 표시한다. 원래 입력한 지역명이나 시간대 이름을 보관하는 컬럼은 아니다. 목록 인덱스 `(owner_user_id, submitted_at DESC, id DESC)`는 소유자를 먼저 제한하고 최근 접수순으로 읽는 조회를 지원한다. 같은 접수 시각에는 id로 순서를 정한다.

### 3. 감사·전달 — 관측/worker 단계의 DDL 초안

아래는 저장 구조 초안이다. 이벤트 종류별 nullable/필수 조합·허용 details 필드·길이·최대 바이트, 상태 전이·시도 만료·조건부 갱신·정리 규칙은 [감사 계약](audit-event-design.md)에 맞춰 구현 전에 확정한다. JSONB라고 임의의 개인정보를 담을 수 있는 것은 아니다.

```sql
CREATE TABLE IF NOT EXISTS public.audit_events (
    event_id UUID PRIMARY KEY,
    schema_version INTEGER NOT NULL CHECK (schema_version > 0),
    actor_key VARCHAR(128),
    audit_session_key VARCHAR(128),
    resource_key VARCHAR(128),
    key_version VARCHAR(50),
    request_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    action VARCHAR(50) NOT NULL,
    outcome VARCHAR(30) NOT NULL,
    reason VARCHAR(100),
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_audit_details_object
        CHECK (jsonb_typeof(details) = 'object')
);

CREATE INDEX IF NOT EXISTS idx_audit_events_actor_time
    ON public.audit_events(actor_key, occurred_at, event_id);
CREATE INDEX IF NOT EXISTS idx_audit_events_request
    ON public.audit_events(request_id);

CREATE TABLE IF NOT EXISTS public.audit_delivery (
    event_id UUID PRIMARY KEY,
    delivery_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    attempt_id UUID,
    attempt_started_at TIMESTAMPTZ,
    delivered_at TIMESTAMPTZ,
    CONSTRAINT fk_audit_delivery_event
        FOREIGN KEY (event_id)
        REFERENCES public.audit_events(event_id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_audit_delivery_due
    ON public.audit_delivery(delivery_status, next_attempt_at, event_id);
```

actor_key는 미인증 실패 시 NULL일 수 있다. 존재하지 않는 대상 요청도 resource_key로 기록한다. 감사에 업무 PK를 향한 FK를 두지 않는 이유는 관측 기록의 독립적인 보관과 알 수 없는 대상을 표현하기 위해서다. 미검증 이메일을 검증된 actor로 취급하지 않는다.

attempt_id와 attempt_started_at은 처리 중단 복구와 이전 시도의 늦은 완료를 구분하기 위한 제안이다. 컬럼 생성만으로 재송신·배타 처리·복구가 구현되지는 않는다. 네트워크 호출 동안 DB 트랜잭션을 유지하지 않는다. received_at은 UBA가 수신 시 기록하며 이 producer 테이블에는 두지 않는다.

### 권한과 적용

관리자가 DDL을 적용하고 앱 실행 계정에 DB·테이블 소유권을 주지 않는다. 우선 users에 필요한 권한만 부여한다.

```sql
GRANT SELECT, INSERT, UPDATE ON public.users TO zetty_backend_app;
```

후속 테이블 권한은 해당 기능 구현 시 추가한다. 감사 원본은 INSERT와 필요한 SELECT, 전달 상태는 SELECT/INSERT/UPDATE, 보관 만료에 따른 DELETE는 별도 관리 권한으로 나눈다. 모든 테이블에 일괄 UPDATE/DELETE를 부여하거나 미래의 감사 원본까지 포함하는 기본 권한을 설정하지 않는다.

`CREATE TABLE IF NOT EXISTS`는 기존 테이블에 컬럼·FK·CHECK를 추가하지 않는다. 기존 DB와의 차이는 명시적인 ALTER로 관리한다. 오류를 무시하고 재실행이 성공했다고 취급하지 않는다. 시드 도구는 기대 스키마와 실제 컬럼·제약·인덱스를 비교하고 불일치를 거부한다.

## 합성 데이터와 검증 계획

- 시드 대상은 기존 합성 고객 200명과 사용자당 신청서 2건, 총 400건이다. 모의 상태·금융값은 시험용 구성으로 실측 고객 분포가 아니다.
- 실존 인물·실제 연락처·유효 주민번호를 사용하지 않는다. 고정 생성 조건과 seed 식별정보로 중복 삽입·기존 데이터 덮어쓰기를 막는다. 첫 연결 확인은 소수로 진행한다.
- 미등록 사용자의 신청서, 존재하지 않는 신청서의 보호정보, 존재하지 않는 감사의 전달 상태가 FK 위반으로 거부되는지 확인한다.
- 참조 중인 부모 DELETE 거부와 중복 보호정보 PK 위반을 확인한다.
- FK가 있어도 타인의 신청서는 존재한다. A의 B 신청서 HTTP 접근 거부와 보호 본문 미반환을 별도로 확인한다.
- 사용자 삭제나 미존재 대상 접근에서도 감사가 독립적으로 남는지 확인한다. 앱 권한으로 감사 원본 UPDATE/DELETE가 거부되는지도 검증한다.
- 고객 수와 AI 평가 표본 수를 혼동하지 않는다. 공격/정상 라벨은 업무 DB·Jev 입력에서 제외한다. API 실행으로 생긴 감사를 평가하며 seed 삽입을 실제 접근 이력으로 표현하지 않는다.

## 법령·기관 방침과 실습 기록

실습은 합성 데이터만 다루고, 운영을 가정한 판단 근거와 실제 검증 결과를 구분해 기록한다. 물리적 FK나 이 테이블 분할 자체가 법령의 요구라는 의미는 아니다.

### 정보 분류와 이번 저장 방식의 이유 (2026-12-06 확인)

여기서 생성하는 값은 실제 사람과 연결되지 않는 테스트 값이다. 아래 분류는 **실제 고객의 같은 종류 정보를 처리한다면** 적용할 구분이다. 암호화해도 원래 개인정보의 법적 성격이나 처리 근거가 사라지는 것은 아니다.

| 항목 | 법적 구분과 이번 설계 |
|---|---|
| 이름·이메일·연락처·주소 | 살아 있는 개인을 알아볼 수 있으면 개인정보다. 신청 당시 기본정보는 암호화하지만 기존 인증용 users.email·display_name은 평문이다. 전체 개인정보 암호화를 구현한 것은 아니다. |
| 연소득·기존 대출잔액·신청금액 | 금융정보이며 실제 금융거래·신용판단의 처리 맥락에 따라 개인신용정보에 해당할 수 있다. 금액이라는 이유만으로 개인정보 보호법 제23조의 민감정보가 되는 것은 아니다. 이번 합성 금융값은 원 단위 BIGINT 평문이다. |
| 장애 여부 | 실제 사람의 건강 상태를 나타내는 정보라면 제23조의 민감정보로 취급해야 한다. 이번에는 합성 bool 값을 우대자격 JSON 안에 암호화한다. 모든 우대자격 상태 코드가 그 자체로 민감정보라는 뜻은 아니다. |
| 주민등록번호 | 시행령 제19조의 고유식별정보다. 주민번호에는 법 제24조의2의 별도 처리 제한이 있어 단순한 동의나 암호화만으로 수집이 허용되지 않는다. 실제 번호 대신 TEST-RRN 문자열만 생성한다. |
| 내부 ID·공개 UUID | 법령이 열거한 고유식별정보와 다르다. 실제 고객과 연결되면 개인정보가 될 수 있으며 UUID를 안다는 사실은 조회 권한을 뜻하지 않는다. |

법 제23조와 시행령 제18조의 민감정보에는 사상·신념, 노동조합·정당 가입·탈퇴, 정치적 견해, 건강·성생활, 유전정보, 범죄경력자료, 개인 식별 목적으로 기술적으로 생성한 생체인식정보, 인종·민족정보가 포함된다. 별도 동의 또는 법령상 근거 등 처리 요건과 안전조치를 함께 검토해야 한다. 시행령 제19조의 고유식별정보는 주민등록번호·여권번호·운전면허번호·외국인등록번호다.

보호정보를 신청서와 분리하면 목록 조회가 기본·식별·우대정보 원문을 불필요하게 읽지 않도록 만들기 쉽다. 그러나 테이블 분할만으로 접근을 차단하지는 않는다. DB 권한, 본인 소유권 조회, 응답 최소화·마스킹, 감사 기록이 함께 필요하다. 이 중 신청 API·마스킹·감사는 후속 구현이다.

저장 시 AES-256-GCM은 키 없이는 내용을 읽기 어렵게 하고 인증 태그로 변경을 검출한다. AAD에 신청 공개 UUID·컬럼·키 버전을 연결하여 다른 신청서나 구역의 암호문으로 바꾸는 경우도 복호화가 실패하도록 한다. 실제 키는 DB 밖 Git 제외 로컬 파일에 두고 DB에는 키 버전만 저장한다. 같은 호스트의 키까지 탈취되면 이 보호 범위는 무너지며 로컬 파일은 운영용 키 관리 시스템을 구현했다는 의미가 아니다.

비밀번호는 원문을 복원할 필요가 없어 BCrypt로 검증하지만, 신청정보는 인가된 조회에서 보여줘야 하므로 복호화 가능한 암호화를 사용한다. BYTEA는 바이트 저장 형식일 뿐 암호화 기능이 아니며 Base64·16진수 표현도 암호화가 아니다. 안전성 확보조치 기준 제7조는 비밀번호·고유식별정보 등 대상과 처리 조건별 암호화 기준을 정한다. 법이 이 두 테이블 구조나 모든 컬럼의 AES-GCM 사용을 직접 지정한 것은 아니다.

UBA에는 장애 여부·소득·식별번호 원문을 보내지 않는다. 후속 감사 설계에서 가명 주체·대상, 조회 구역, 시각, 허용/거부 및 실제 반환 범주·건수를 관측한다. 이번 시드 생성은 사용자 행동 이력이나 AI 탐지 결과가 아니다.

- [개인정보 보호법 제2조: 개인정보 등 정의](https://www.law.go.kr/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1030669293)
- [개인정보 보호법 제23조: 민감정보 처리 제한](https://www.law.go.kr/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1029335115)
- [시행령 제18조: 민감정보 범위](https://www.law.go.kr/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1027504253)
- [시행령 제19조: 고유식별정보 범위](https://www.law.go.kr/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1031658687)
- [개인정보 보호법 제24조의2: 주민등록번호 처리 제한](https://www.law.go.kr/lsLinkCommonInfo.do?lsJoLnkSeq=1006184231)
- [신용정보의 이용 및 보호에 관한 법률 제2조](https://www.law.go.kr/lsInfoP.do?lsId=001540)

| 참고 사항 | 설계 반영 | 남길 증거 |
|---|---|---|
| 안전성 확보조치 기준의 접근권한·암호화 | DB 역할 분리·소유권 검사·비밀번호 해시·보호정보 암호화 | 적용 조건·선택 이유, 권한 거부·암호화/복호화·마스킹 검증 |
| 접속기록 보관·점검 | 원본과 전달 상태 분리, 개인정보 원문 없는 관측 | 기록 항목·저장 주체·보관 근거, 성공/거부·변경 권한 검증 |
| HF의 정보 종류별 보유정책 | 보유 대상·기산점·기간·예외 구분 | 실습 종료 시 합성 데이터 정리와 모의 Clock을 통한 만료 경계 검증 구분 |

일반 파일 로그의 30일/3GB는 감사 DB의 법정 보관기간이 아니다. HF는 금융거래 종료 후 5년과 회원정보 등의 별도 기간을 명시하지만, 미실행·취소 신청서를 무조건 생성일부터 5년 보유하는 근거로 사용하지 않는다. 현행 기준 제8조는 정보주체를 제외한 접속자의 기록을 대상으로 하므로 고객 본인 조회 로그 모두에 같은 의무가 적용된다고 설명하지 않는다. 기산점인 업무 종료 조건이 미확정이므로 ERD에 임의의 삭제 예정일을 추가하지 않는다.

법적 정보 분류 확인일: 2026-12-06. HF 보유정책 참고 확인일은 2026-11-29이며 이번에 재검증하지 않았다. 로컬 암호 명세·실행 결과는 스크립트 문서에 기록하고, 금융기관 전체의 법규 준수를 달성했다고 표현하지 않는다.

- [HF 개인정보 처리방침](https://www.hf.go.kr/ko/sub05/sub05_09_01_01.do)
- [개인정보의 안전성 확보조치 기준](https://www.law.go.kr/LSW/admRulInfoR.do?admRulSeq=2100000281400)
- [PostgreSQL 17 Constraints](https://www.postgresql.org/docs/17/ddl-constraints.html)
- [PostgreSQL 17 Identity Columns](https://www.postgresql.org/docs/17/ddl-identity-columns.html)
- [PostgreSQL 17 잠금과 동시성](https://www.postgresql.org/docs/17/explicit-locking.html)
- [PlantUML Information Engineering 표기](https://plantuml.com/ie-diagram)
