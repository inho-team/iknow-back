# 사용자별 메모와 보고서 작업을 저장하는 방법

저장 구성을 선택한 독립 소비 예제에서만 사용한다. `-Pstorage=jdbc`, `-Pstorage=mybatis` 또는 `-Pstorage=jpa`로 빌드하고 `example.workflows.enabled=true`를 설정한다. 기본값에서는 라우트를 등록하지 않는다. 메모 기능을 포함하면 `NoteStore` 예제도 함께 빌드한다. 새 예제는 세 구성 모두에서 동일한 SQL 제약과 조건부 갱신을 사용하도록 Spring JDBC로 구현했다.

[모듈 구성과 빌드 옵션](spring-modules.md)에서 계정·조직·메모·보고서를 각각 선택한다. 아래 API 계약은 해당 모듈을 포함한 경우에 적용한다.

계정 모듈을 제외하면 외부 인증 시스템이 `workflow_token`에 토큰 해시와 사용자 ID, 만료 시각을 등록하고 해지한다. 조직을 사용한다면 외부 사용자 ID와 일치하는 `workflow_account.id` 및 고유한 `username`을 동기화해야 한다. 조직 관리자와 구성원 외래 키가 이 명부를 참조한다. 외부 전용 계정에는 로컬 로그인용 비밀번호를 발급하지 않는다. 메모를 제외한 경우 보고서가 참조할 원본은 같은 소유자의 기존 `workflow_item` 행(`kind='note'`)이어야 한다.

## 업무 오류의 표시 언어

`iknow.problem-details.enabled=true`이면 업무 오류(`WorkflowFailure`)의 `application/problem+json` 본문에서 `detail`을 `Accept-Language`에 맞춰 표시한다. `ko-KR`은 한국어로, `en`은 영어로 처리한다. 지원 언어가 없거나 헤더가 비어 있거나 잘못된 경우 영어로 응답한다. 실제 언어는 `Content-Language`에 표시하고 `Vary: Accept-Language`를 보낸다. 클라이언트는 번역문 대신 `code`로 오류를 구분한다.

`features/shared/src/main/resources/messages/{ko,en}.yml`에 같은 키를 유지한다. 업무 기능을 켤 때 키가 서로 다르거나 번역이 비어 있으면 시작에 실패한다. `WorkflowMessagesTest`에서 전체 도메인 오류와 키를 대조한다. 성공 응답의 메모 제목과 식별자는 번역하거나 감싸지 않는다.

## 운영 서비스에 연결하기 전에 결정할 사항

- 테스트는 H2 또는 별도 PostgreSQL 스키마에 `core/application/src/storage/resources/schema.sql`을 실행한다. 기존 서비스에서는 아래 PostgreSQL 마이그레이션을 적용한다. 운영 DB에서 예제 전체 초기화 스크립트를 반복 실행하지 않는다.
- 신뢰할 수 있는 인증 서비스가 사용자별로 충분히 긴 무작위 불투명 토큰을 발급한다. 예제는 32~256자의 영숫자와 마침표, 밑줄, 물결표, 하이픈을 허용한다. 원문을 UTF-8로 인코딩한 SHA-256 소문자 16진수와 고유한 사용자 식별자, 만료 시각을 각각 `workflow_token.token_hash`, `owner_id`, `expires_at`에 저장한다. 비밀번호를 토큰으로 사용하지 않는다. 로그아웃 시 해당 행을 삭제한다. 외부 발급 토큰은 기존 방식대로 사용할 수 있으며 org: 접두사는 조직에 예약한다.
- Spring은 각 요청의 Bearer 토큰을 확인한다. 요청 본문에서 사용자 ID를 받지 않는다. 유효한 세션이 없으면 401을 반환한다. 다른 사용자의 리소스와 존재하지 않는 리소스는 모두 404로 처리한다. 조직을 명시하지 않으면 개인 소유자 범위만 조회한다.
- `workflow_item.original_value`에는 최초 본문 값이 유지된다. 원문 보존 기간과 재시도 허용 기간을 정하고 삭제 시 원문과 멱등성 기록을 함께 처리한다. 활성 메모와 그 멱등 키는 자동 삭제 대상에서 제외한다.

## 요청 제한 시간 검증

PostgreSQL은 트랜잭션 시작 시각을 `CURRENT_TIMESTAMP`로 반환한다. 같은 계정의 로그인 요청이 행 잠금을 기다리는 동안 다른 요청이 제한을 시작하면 두 시각의 차이만큼 `Retry-After`가 길어질 수 있다. `JdbcQuota`는 잠금을 얻은 뒤 별도의 쿼리로 `statement_timestamp()`를 읽는다. 비밀번호 검증은 한도 집계 트랜잭션을 열기 전에 끝낸다.

[업무 통합 검사](../spring/example/core/application/src/reportsTest/java/example/WorkflowTest.java)는 PostgreSQL 트랜잭션을 먼저 시작한 뒤 한도 집계를 지연시켜 기준 시각을 검사한다. 동시 로그인 검사에서는 잘못된 비밀번호로 12회 요청하면 5회는 401, 나머지는 429이고 재시도 시간이 1~60초인지 확인한다.

## 타입과 오류 계약

외부 인증 주체는 `AccountId`로 보존한다. `alice`, `fixture` 같은 ID를 허용하고 조직에 예약한 `org:` 접두사는 거부한다. 조직·메모·작업의 ID는 각각 별도의 UUID 형식 값 객체로 검증한다. 암호와 세션 토큰은 문자열 표현에서 숨긴다. 공통 패키지와 기능 패키지는 JSpecify의 `@NullMarked`를 사용하며 선택 입력과 응답이 없는 경로에 `@Nullable`을 표시한다.

아래 코드는 업무 오류 처리기가 사용하는 계약이다. 문제 상세 응답을 켜면 `application/problem+json` 본문에 상태·코드·안전한 설명이 포함된다. 본문을 끈 경우에도 `Cache-Control: no-store`와 인증·재시도 헤더는 유지한다.

| HTTP | code |
| --- | --- |
| 400 | `VALIDATION_FAILED`, `INVALID_IDEMPOTENCY_KEY`, `INVALID_IF_MATCH` |
| 401 / 403 | `UNAUTHORIZED` / `FORBIDDEN` |
| 404 | `REGISTRATION_CLOSED`, `MEMBER_NOT_FOUND`, `NOTE_NOT_FOUND`, `JOB_NOT_FOUND`, `REPORT_NOT_FOUND` |
| 409 | `USERNAME_TAKEN`, `ADMIN_ROLE_CONFLICT`, `IDEMPOTENCY_CONFLICT` |
| 412 / 428 | `REVISION_MISMATCH` / `IF_MATCH_REQUIRED` |
| 429 | `RATE_LIMITED` |

## API 계약

[Spring OpenAPI 3.1 명세](../spring/contract/openapi.json)는 네 기능을 모두 켠 예제의 직접 호출 계약입니다. 오류 본문은 `iknow.problem-details.enabled=true`, 요청 ID는 `iknow.request-id.enabled=true`일 때 적용됩니다.

모든 경로는 `/api/v1` 아래에 있다. 성공 응답은 JSON이며 쓰기 요청에는 JSON 객체의 지정 필드 하나만 보낸다. 반환된 ID는 문자열이다.

| 요청 | 동작 |
| --- | --- |
| POST /notes | title과 Idempotency-Key를 받는다. 최초 생성 결과와 버전 1의 ETag를 201로 반환한다. |
| GET /notes/{id} | 본인의 현재 메모와 강한 ETag를 돌려준다. |
| PATCH /notes/{id} | title과 If-Match를 받는다. 조건이 없으면 428, 버전이 다르면 412를 반환한다. 성공하면 200과 새 ETag를 반환한다. |
| POST /report-jobs | reportId에는 본인 메모의 ID를 사용한다. Idempotency-Key로 작업을 등록하고 202와 작업 ID를 반환한다. |
| GET /report-jobs/{id} | 본인의 작업 ID와 상태를 반환한다. 초기 상태는 queued이다. 워커를 활성화하면 succeeded 또는 failed로 바뀐다. |

제목은 공백만으로 구성할 수 없고 길이는 Java 문자열 기준 255 이하다. 작업 키는 영숫자와 하이픈, 밑줄을 포함하는 1~128자다. 같은 소유자와 종류에서 같은 키를 다시 보내면 DB 고유 제약으로 중복 등록을 막는다. 본문이 다르면 409를 반환한다. 재시도는 최초 응답을 재현하므로 최신 상태는 GET으로 조회한다. 생성은 자동 커밋 단일 INSERT로 처리한다. 별도 트랜잭션 안에 이 호출을 넣으려면 PostgreSQL에서 제약 위반 후 조회가 가능하도록 트랜잭션 경계를 먼저 조정한다.

## 독립 검사

저장소 루트에서 다음 명령을 실행한다. PostgreSQL을 함께 검사하려면 빈 테스트 전용 DB의 쿼리 문자열 없는 JDBC 주소, 사용자와 비밀번호를 각각 `IKNOW_TEST_PG_URL`, `IKNOW_TEST_PG_USER`, `IKNOW_TEST_PG_PASSWORD` 환경 변수로 주입한다. 테스트 계정에는 스키마 생성 권한이 필요하다. 각 실행에서 임의 스키마를 만들고 종료 시 그 스키마만 삭제한다.

```sh
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository
./spring/verify-consumer.sh "file://$PWD/spring/build/repository" 4.0.6
./spring/verify-consumer.sh "file://$PWD/spring/build/repository" 4.1.1
```

WorkflowTest는 HTTP 생성 요청 12건의 전체 소요 시간, DB 행 수, 두 수정 요청의 충돌, 재시도 결과, 권한과 롤백을 검사한다. StorageReadinessTest는 H2 풀을 고갈시킨 뒤 연결 반환부터 첫 정상 응답까지의 시간을 기록한다. 이 수치는 로컬 회귀 검사 결과다. 실제 트래픽 규모와 지연 목표는 서비스별 부하 시험에서 결정한다.

## 로그인과 조직 관리

모든 계정과 조직 API도 `/api/v1` 아래에 있다. Spring과 직접 통신하는 클라이언트는 토큰을 처리해야 한다. 브라우저에서는 Next.js의 같은 경로를 사용한다.

- `example.workflows.registration=true`를 설정해야 POST /accounts가 열린다. 가입은 기본적으로 닫혀 있다. username은 소문자, 숫자, 하이픈, 밑줄 3~64자다. password는 12~256자다. Spring Security의 PBKDF2 인코더를 사용하며 사용자 이름이 중복되면 409를 반환한다.
- POST /session은 username과 password로 인증한다. 성공하면 무작위 32바이트 토큰과 유효 기간 `expiresIn`(양의 정수, 초 단위, 예제 기본값 3600)을 반환한다. BFF는 이 값을 세션 쿠키의 `Max-Age`로 사용한다. DELETE /session은 제시된 세션만 폐기한다. Spring에 직접 호출하면 토큰이 없거나 잘못된 경우에도 204를 반환한다. 로그아웃에는 요청 한도를 적용하지 않는다. 만료 시 재로그인이 필요하다. 만료된 토큰 행은 배치 정리 대상으로 관리한다.
- POST /organizations에 name을 보내면 생성자가 관리자가 된다. GET /organizations는 현재 계정이 속한 조직과 역할을 반환한다. 별도 계정 행이 없는 기존 발급 토큰은 개인 경로만 사용한다.
- 관리자는 PUT /organizations/{id}/members/{username}에 role을 viewer 또는 editor로 보내 구성원을 추가하거나 권한을 바꾼다. DELETE는 구성원을 제외한다. 관리자 본인의 역할은 변경할 수 없다.
- 메모·보고서 요청에 X-Organization-Id를 지정하면 관리자와 편집자는 읽고 쓸 수 있고 조회자는 읽기만 가능하다. 탈퇴하거나 권한을 바꾼 뒤에는 다음 요청부터 반영된다. 조직 내 멱등 키는 조직 구성원이 공유하므로 각 작업에 무작위 UUID를 사용한다.

## 보고서 생성

`example.workflows.worker=true`를 설정하면 워커가 기본 1000ms 간격으로 대기 작업을 하나씩 처리한다. `example.workflows.interval`은 밀리초 단위다. 같은 행은 한 트랜잭션에서만 처리하며 잠긴 행은 건너뛴다. 원본이 없거나 소유자가 다르면 failed가 된다. 트랜잭션이 롤백되면 작업은 queued로 남아 다시 처리된다. 완료 후 GET /report-jobs/{id}/result에서 처리 시점의 noteId, title, revision, generatedAt을 JSON으로 받는다. 완료 전에는 404를 반환한다.

## PostgreSQL 배포와 복구

1. v3 이전 DB와 Contract는 정비 창에서 쓰기를 차단한다. v3 이상은 [온라인 이관 절차](migrations.md)에 따라 확장 후 새 앱을 배포하고 구 앱을 제거한다. 대상 DB와 스키마를 확인하고 백업한다. psql 연결 정보는 PGHOST, PGPORT, PGDATABASE, PGUSER와 비밀 저장소 또는 .pgpass로 지정한다. 아래 명령은 기본 스키마를 기준으로 한다.
2. `pg_dump -Fc -f before-v3.dump`로 새 백업을 만들고 별도 빈 DB에서 복원을 확인한다. `./spring/migrations/migrate.sh`를 실행한다. 새 DB에서는 기초 스키마부터 설치한다. 기존 v1 DB에서는 고유 제약과 열을 확인하고 확장한다. v2에서 v3로 올릴 때 기존 SQL의 체크섬을 유지하고 요청 한도 테이블, 작업 완료 시각과 보존 표시를 추가한다. 같은 버전의 파일 내용이 바뀌면 중단한다. 이미 적용한 SQL 파일을 변경하지 않고 이후 버전을 추가한다.
3. 애플리케이션의 `spring.sql.init.mode=never`를 설정한다. 업무 테이블 접근 권한을 부여한 런타임 계정으로 배포한다. 워커는 이전 작업까지 처리하므로 대기열을 확인하고 켠다. 가입을 공개하기 전에는 서비스의 요청 제한과 가입 정책을 설정한다.
4. v1~v3 트랜잭션은 실패 시 롤백된다. 이후 버전은 이미 커밋된 DDL과 인덱스 유효성을 확인한 뒤 재개한다. 적용 후 복구가 필요하면 쓰기와 워커를 중지하고 별도 빈 DB에 `pg_restore --exit-on-error -d 복구DB before-v3.dump`를 실행한다. 변경 이후 데이터 차이를 확인하고 이전 앱과 복구 DB로 전환한다. 기존 DB는 보존한다.

`./spring/migrations/test.sh`는 이름이 _test로 끝나는 테스트 전용 DB에서만 실행한다. 임시 스키마에 충돌을 만들고 롤백과 재적용, 기존 메모 버전 및 토큰 보존을 검사한다.

## 요청 제한

워크플로 기능을 켜면 같은 DB를 사용하는 Spring 인스턴스가 요청 횟수를 공유한다. 최초 요청부터 고정된 시간 구간을 사용하며, 한도에 도달하면 HTTP 429와 남은 초를 나타내는 Retry-After를 반환한다. 성공한 로그인은 계정의 연속 실패 횟수를 초기화한다. 요청 재전송도 횟수에 포함되므로 제한이 풀린 뒤 최초 키와 본문을 그대로 보낸다.

| 대상 | 한도 |
| --- | --- |
| 가입 및 로그인 | IP당 가입은 시간당 5회, 로그인은 분당 30회다. 계정별로 15분 안에 인증이 5회 연속 실패하면 60초간 제한한다. |
| 조직 생성과 권한 변경 | 계정당 분당 10회다. |
| 메모 생성 및 수정 | 계정당 분당 60회다. |
| 보고서 생성 | 계정당 분당 5회이며 조직에서는 조직당 분당 30회도 적용한다. |
| 조직, 메모, 작업과 결과 조회 | 계정당 합계 분당 120회다. |

IP는 기본적으로 Spring에 직접 연결한 주소다. BFF 뒤에서는 프록시가 클라이언트의 기존 값을 제거하고 단일 IP로 덮어쓰는 헤더를 Next.js의 WORKFLOW_TRUSTED_IP_HEADER에 지정한다. Spring에는 `example.workflows.trusted-bff`로 실제 BFF의 고정 접속 IP 하나를 지정한다. 이때만 BFF가 전달한 X-Workflow-Client-IP를 사용한다. 신뢰 경계를 보장할 수 없으면 두 값을 설정하지 않는다. 이 경우 같은 BFF의 가입과 로그인 한도를 공유한다. 비정상 HTTP 본문과 미인증 요청에 대한 외곽 트래픽 제한은 게이트웨이에서 별도로 적용한다.

## DB 정리 작업

먼저 v3 마이그레이션을 실행한다. 워크플로를 켜면 만료된 요청 집계 행을 정리한다. 세션과 보고서의 자동 삭제는 `example.workflows.cleanup=true`로 명시적으로 활성화한다. 워커를 끈 인스턴스에서도 독립적으로 동작한다. 배치 간격은 `example.workflows.cleanup-delay`로 지정하며 기본값은 60000ms다.

- 한 번에 만료된 세션 최대 1000개와 보존 기한이 지난 작업 최대 100개를 처리한다. 누적량이 크면 반복 실행하고 처리 지연을 관찰한다.
- `example.workflows.retention-days`의 기본값은 30일이고 최솟값은 1일이다. 완료 시각이 있는 succeeded와 failed 작업만 대상으로 삼는다. 이전 성공 작업은 생성 시각을 이관한다. 완료 시각이 없는 이전 실패 작업은 보존한다.
- 법적 보존 등 예외 대상은 관리자가 미리 workflow_item의 retention_hold를 true로 설정한다. 대기 중인 작업, 보존 표시가 있는 작업과 메모는 삭제하지 않는다. 작업의 결과와 멱등 키가 포함된 작업 행을 같은 트랜잭션에서 순서대로 지운다. 보존 기간이 끝난 키를 다시 사용하면 새 작업이 생길 수 있다.
- 활성화 전 복원을 검증하고 아래 조회로 기본 30일 기준의 대상 수를 검토한다. 중지할 때는 모든 인스턴스의 cleanup 설정을 끈다. 이미 삭제한 데이터는 백업을 별도 DB에 복원한 뒤 필요한 행을 확인한다.

```sql
SELECT count(*) FROM workflow_token WHERE expires_at <= CURRENT_TIMESTAMP;
SELECT count(*) FROM workflow_item
 WHERE kind='job' AND current_value IN ('succeeded','failed')
 AND NOT retention_hold AND completed_at <= CURRENT_TIMESTAMP - INTERVAL '30 days';
```

## 보관 파일 정리

[정리 도구](../spring/maintenance/retention.py)는 로컬 파일 기반 서비스에 사용한다. 전용 디렉터리의 닫힌 파일만 관리한다. 다른 서비스, 외부 로그 플랫폼과 객체 저장소의 보존 설정은 변경하지 않는다.

1. 쓰기 권한을 제한한 /var/lib/iknow/archives에 UTC 기준 iknow-YYYY-MM-DD.log.gz 및 iknow-YYYY-MM-DD.dump 파일을 보관한다. 심볼릭 링크, 하드 링크, 파일명 뒤에 .hold가 붙은 표시 파일이 있는 원본은 건너뛴다.
2. 파일명에 적힌 날짜와 마지막 수정 시각이 모두 로그 30일, 백업 14일을 초과해야 한다. 백업은 최근 14일 내의 비어 있지 않은 백업을 별도 DB에 실제 복원한 뒤 그 파일명에 .restored를 붙인 표시 파일을 만든 경우에만 정리한다. 표시 파일의 수정 시각이 백업보다 빠르면 인정하지 않는다.
3. `python3 spring/maintenance/retention.py /var/lib/iknow/archives`로 대상 수를 확인한다. 수동 삭제는 --apply를 붙인 경우에만 실행한다.
4. Linux에서는 iknow 계정에 대상 디렉터리 관리 권한을 부여한다. 스크립트를 /opt/iknow/retention.py에, [서비스](../spring/maintenance/iknow-retention.service)와 [타이머](../spring/maintenance/iknow-retention.timer)를 /etc/systemd/system에 설치한다. 검토 후 /etc/iknow/retention.enabled를 만들고 `systemctl daemon-reload`와 `systemctl enable --now iknow-retention.timer`를 실행하면 매일 UTC 03시 15분에 처리한다. 중지할 때는 활성화 표시를 제거하고 타이머를 비활성화한다.

## 감사 이벤트 기준

| 이벤트 | 허용 필드 |
| --- | --- |
| 계정 생성 | 시각, requestId, 결과, 내부 계정 ID |
| 로그인 성공·실패 | 시각, requestId, 결과 코드, 가명 식별자 |
| 로그아웃 | 시각, requestId, 결과 |
| 권한 변경·제외 | 시각, requestId, 조직 ID, 행위자와 대상의 내부 ID, 전후 역할 |

운영 서비스에서 감사 저장소를 연결할 때 [민감정보 제외 규칙](security.md)을 적용합니다.

## 업무 API 오류

예상된 오류는 기본적으로 본문 없이 상태와 Cache-Control: no-store를 반환합니다. 인증 실패(401)는 WWW-Authenticate: Bearer를, 요청 한도 초과(429)는 Retry-After를 함께 보냅니다. iknow.problem-details.enabled=true이면 같은 헤더와 함께 application/problem+json을 반환합니다. iknow.request-id.enabled=true이면 requestId가 본문에도 포함됩니다.

메모 미발견은 NOTE_NOT_FOUND, 아이디 중복은 USERNAME_TAKEN, 권한 부족은 FORBIDDEN, 한도 초과는 RATE_LIMITED입니다. 조직 생성은 문자열 name 하나만, 구성원 권한 변경(PUT)은 문자열 role 하나만 받습니다. 추가 필드나 잘못된 자료형은 400 VALIDATION_FAILED로 거부합니다. 구성원 제외(DELETE)에는 본문이 필요 없습니다.

## OpenAPI 갱신과 검증

버전 1.0.0의 `spring/contract/openapi.json`은 Spring 직접 호출용 Bearer 인증과 성공·오류 응답을 정의합니다. 브라우저 세션 쿠키는 프런트 BFF에서 관리합니다. 명세는 테스트에서 생성하며 운영 서버에는 명세 조회 경로를 추가하지 않습니다.

1. 루트에서 `./spring/gradlew -p spring check publishAllPublicationsToCandidateRepository`로 로컬 후보를 준비합니다. 새 응답이나 경로가 있으면 예제의 OpenApiContract와 실제 HTTP 응답 검사를 함께 갱신합니다.
2. `./spring/gradlew -p spring/example "-PiknowRepository=$PWD/spring/build/repository" -Pstorage=mybatis -PwriteOpenApi=true :core:application:test --tests example.OpenApiContractTest`로 명세를 생성하고 변경 내역을 검토합니다.
3. 쓰기 옵션 없이 `./spring/verify-consumer.sh "$PWD/spring/build/repository" 4.0.6`과 같은 명령의 4.1.1 버전을 실행합니다. 전체 기능을 선택한 소비자 테스트에서 MVC 매핑과 명세의 경로를 대조하고 두 번 생성한 결과를 커밋본과 비교합니다. 웹 모듈은 같은 Problem 스키마로 실제 오류를 검사합니다.
4. 프런트는 검토한 커밋의 명세를 contracts/upstream.openapi.json으로 복사하고 pnpm api:generate와 pnpm check를 실행합니다.

### 가입·로그인 IP 한도

IPv4는 주소별로, IPv6는 상위 64비트별로 집계한다. IPv4 매핑 주소는 IPv4와 합친다. BFF의 신뢰 여부는 전체 주소로 먼저 비교한다. 단일 IP 리터럴만 사용하고 호스트명·영역 ID·중복 헤더는 무시해 직접 연결 주소로 집계한다. IPv6 키가 바뀌므로 배포 직후 기존 한도 창이 초기화될 수 있다.

### 비밀번호 전환

`example.workflows.pbkdf2-iterations=600000`을 기본값으로 사용한다. 개발 PC에서 7회 측정한 새 해시 검증 중앙값은 186ms였다. 배포 전에 [기존 해시 호환·갱신과 서버 측정 절차](security.md#계정-해시와-전환)를 확인한다.

## 선택 예제 — 구매 승인과 정산

기존 PostgreSQL 워크플로 스키마와 사용자 인증을 준비합니다. 별도의 DB 소유자로 `sh spring/migrations/approvals/apply.sh`를 실행합니다. 각 파일의 해시와 성공 이력은 `approval_migration`에 남습니다. V2는 증빙 칼럼을 추가하고 기존 행을 채운 뒤 필수로 바꿉니다. 기존 대형 테이블의 인덱스를 온라인으로 추가할 때는 트랜잭션 파일 바깥에서 `CREATE INDEX CONCURRENTLY`를 실행합니다. 앱 계정에는 스키마 소유권을 주지 말고 감사 테이블은 SELECT와 INSERT만 허용합니다.

빌드에서 `-Pstorage=mybatis -PwithApprovals=true`를 지정하고 실행할 때 `example.workflows.enabled=true`와 `example.approvals.enabled=true`, `iknow.problem-details.enabled=true`를 설정합니다. 기본 빌드에는 포함되지 않습니다. 최초 관리자는 운영자가 `approval_member(org_id,actor,role)`에 사용자 식별자와 ADMIN 역할로 등록합니다. 이후 관리자는 `PUT /api/v1/approval-members/{account}`에 JSON 문자열 역할을 전송하거나 DELETE로 회수합니다. 기존 조직 권한과 별개입니다.

[OpenAPI 계약](../spring/contract/approvals.json)의 모든 요청에는 Bearer 인증과 X-Organization-Id가 필요합니다. REQUESTER는 자신의 초안을 수정·제출·취소합니다. APPROVER는 의견과 함께 승인·반려합니다. ADMIN은 승인 건을 지급하고 멤버와 실패 이벤트를 관리합니다. AUDITOR와 ADMIN은 감사 로그와 정산을 조회합니다. 보고서 기간은 UTC 양 끝 날짜를 포함하며 CSV 합계는 통화별로 분리합니다.

아웃박스는 한 트랜잭션에서 한 건을 잠급니다. 알림은 이벤트 번호와 종류만 남기는 예제입니다. 정산은 항목을 저장한 뒤 완료 상태로 바꿉니다. 실패는 세이브포인트까지 되돌리고 지수 지연과 지터로 재시도합니다. 5회 실패한 이벤트는 dead 상태가 됩니다. 관리자는 `POST /api/v1/approval-outbox/{id}/redrive`로 재시도할 수 있습니다. 매시간 완료 30일, 실패 90일이 지난 행을 최대 100건 삭제합니다.
