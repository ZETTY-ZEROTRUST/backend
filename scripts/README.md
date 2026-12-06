# Backend 로컬 합성 신청서 시드

`seed_loan_applications.py`는 기존 `seed0001@example.test`부터 `seed0200@example.test`까지의 활성 사용자 200명에게 신청서 두 건씩을 준비한다. 사용자나 기존 대출 행을 갱신·삭제하지 않는다. 기본 연결은 Docker의 `zetty-policy-finance-postgres-1` / `zetty_backend` / `zetty_admin`이다. 앱 시작 시 자동 실행하지 않는다.

backend 디렉토리에서 Java 21을 `JAVA_HOME`으로 선택한 뒤 실행한다. 또는 각 명령에 `--java /실제/JDK21/bin/java`를 지정한다.

```sh
python3 -B scripts/seed_loan_applications.py schema
python3 -B scripts/seed_loan_applications.py seed
python3 -B scripts/seed_loan_applications.py verify
python3 -B scripts/seed_loan_applications.py sample
```

- `schema`: 신청서·보호정보 두 테이블을 추가하고 컬럼·제약·인덱스 형태를 검사한다. 기존 users는 생성하거나 변경하지 않는다.
- `seed`: 실제 이메일→사용자 ID를 확인하고 신청서 400건과 보호정보 400건을 한 트랜잭션에서 넣는다. 기존 값이 예상값과 일치하면 무변경, 다르면 오류로 종료한다.
- `verify`: 400건의 금융값·소유자 및 보호정보 1,200개 필드의 인증 복호화·내용 일치를 검사한다.
- `sample`: DB에서 합성 신청서 **한 건**을 읽어 복호화한 예시를 출력한다. 출력의 `*_ciphertext` 키 아래 객체는 설명용 복호화 결과이며 DB의 실제 저장값은 BYTEA 암호문이다. 일반 명령은 보호정보 원문을 출력하지 않는다.

Python 표준 라이브러리와 `LoanSeedCrypto.java`의 JDK 암호 기능을 사용한다. 새 라이브러리 설치나 Gradle 변경은 필요 없다. 다른 키의 대출 데이터가 섞인 DB에서는 안전하게 실패할 수 있으므로 현재 전용 합성 DB 범위의 도구다.

## 암호화와 키

AES-256-GCM, 암호화마다 무작위 12바이트 nonce, 16바이트 인증 태그를 사용한다. BYTEA 봉투는 `버전 1바이트 || nonce 12바이트 || 암호문 || 태그 16바이트`다. AAD는 `zetty-loan|v1|신청 공개 UUID|컬럼 이름|키 버전`으로 행·구역 연결을 검증한다. DB의 키 버전은 `local-seed-v1`이며 실제 키가 아니다.

최초 시드 때 `backend/.env.seed-loans.local`에 32바이트 무작위 키를 생성한다. 파일은 Git 제외·권한 0600이며 기존 파일을 덮어쓰지 않는다. DB에 암호문이 있는데 키가 없거나 키가 다르면 작업을 거부한다. 키는 명령행 인자·SQL·문서에 넣지 않는다. 이 파일을 삭제하면 저장된 보호정보를 복호화할 수 없으므로 DB와 함께 로컬 보관하되 커밋하지 않는다. 운영용 키 관리·키 교체 API는 구현하지 않았다.

금융 금액과 신청 상태·소유 관계는 평문이다. 실제 연락처·주민번호 대신 TEST-PHONE·TEST-RRN 대체값만 생성한다. 암호화·분리의 목적과 법적 분류는 [DB 설계 설명](../docs/database-design.md)을 따른다.

## 실행 증거 (2026-12-06)

- 최초 생성: 사용자 200명 유지, 신청서 400건·보호정보 400건 삽입.
- 검증: 사용자마다 2건, 보호정보 누락 0건, 1,200개 보호 필드 복호화·내용 일치.
- 재실행: `inserted=0 unchanged=400`. 전체 사용자·신청서·암호문 행의 집계 지문이 전후 동일했다.
- 키 파일 권한 0600과 Git 제외 확인.
- 단위·암호화 테스트 6개 PASS: 실제 사용자 ID 매핑, 계정 누락·상태 오류, 세 JSON 왕복, nonce 차이, 잘못된 키·UUID/컬럼/버전 AAD·암호문/태그 변조 거부, 기존 내용 충돌·보호행 누락 거부.
- 실제 PostgreSQL 테스트 3개 PASS: FK·UNIQUE·삭제 RESTRICT, 금액 CHECK·NULL 한도, 보호행 삽입 실패 시 부모와 앞선 삽입까지 롤백. 검증용 트랜잭션을 모두 롤백했고 사용자·신청서·보호정보·시퀀스의 전후 지문이 일치했다.

Java 21의 `JAVA_HOME`을 선택한 상태에서 테스트를 실행한다.

```sh
LOAN_TEST_JAVA="$JAVA_HOME/bin/java" python3 -m unittest discover -s scripts/tests -v
RUN_LOAN_POSTGRES_TESTS=1 LOAN_TEST_JAVA="$JAVA_HOME/bin/java" python3 -m unittest discover -s scripts/tests -v -k LoanPostgresTests
```

첫 명령은 단위·암호화 6개를 실행하고 DB 테스트 3개는 명시적으로 건너뛴다. 두 번째 명령은 지정한 로컬 PostgreSQL에 연결해 DB 테스트 3개를 수행한다. HTTP 로그인·소유권 테스트를 포함한 명령이 아니다.

신청 시각과 생성 시각은 재현 가능한 고정 합성 시각이며 실제 접수·조회 이력이 아니다. 이 실행은 업무 API·객체 인가·마스킹·감사·UBA 동작 검증을 포함하지 않는다.

pgAdmin에서 `zetty_admin`으로 `zetty_backend`의 Query Tool을 열어 연결 관계를 확인할 수 있다. 아래 쿼리는 비밀번호 해시나 보호정보 원문을 선택하지 않는다.

```sql
SELECT u.id AS user_id, u.email,
       a.id AS application_id, a.application_public_id,
       a.application_status, a.annual_income,
       a.existing_loan_balance, a.requested_amount, a.estimated_limit,
       octet_length(d.basic_info_ciphertext) AS basic_encrypted_bytes,
       octet_length(d.identifier_ciphertext) AS identifier_encrypted_bytes,
       octet_length(d.eligibility_ciphertext) AS eligibility_encrypted_bytes
FROM public.users u
JOIN public.loan_applications a ON a.owner_user_id = u.id
JOIN public.loan_protected_details d ON d.application_id = a.id
WHERE u.email = 'seed0098@example.test'
ORDER BY a.id;
```

2026-11-28 제거한 기존 Auth/API·log-pipeline 계약 동기화 스크립트는 복원하지 않는다.
