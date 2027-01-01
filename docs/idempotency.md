# JDBC, MyBatis, JPA에서 중복 요청 처리하기

`iknow-back-idempotency`는 같은 데이터베이스에서 요청 기록과 업무 변경을 한 번에 커밋합니다. 1.7.0은 로컬 후보입니다. [후보 저장소](spring.md#후보-버전-검증)에서 의존성을 가져오고 [V8](../spring/migrations/versions/V8__idempotency.sql)을 먼저 적용합니다.

```groovy
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.7.0')
    implementation 'run.iknow.back:iknow-back-idempotency'
}
```

## 호출 순서

1. 서비스에서 요청마다 인증과 권한을 검사합니다. 서버가 정한 소유 범위와 작업 이름을 클라이언트의 재시도 키와 결합합니다. 예제는 사용자 ID로 범위를 정합니다. 조직 단위 서비스에서는 조직 간에 키가 공유되지 않도록 범위를 정합니다.
2. 결과에 영향을 주는 모든 입력을 정해진 순서와 인코딩으로 직렬화합니다. 재시도 시각이나 추적 ID는 제외합니다. 입력 규약을 바꾸면 작업 이름의 버전도 변경합니다.
3. 자동 커밋을 끈 READ COMMITTED 트랜잭션에서 같은 연결을 사용합니다. 아래 코드는 [메모 예제](../spring/example/core/application/src/notes/java/example/IdempotentNotes.java)의 핵심 부분입니다.

```java
var key = new IdempotencyKey(stamp.actor(), "note.create.v1", requestKey);
byte[] input = (note.id() + ":" + note.topic()).getBytes(StandardCharsets.UTF_8);
var result = JdbcIdempotency.execute(connection, key, input, () -> {
    notes.insert(note, stamp);
    return Long.toString(note.id());
});
```

4. 호출자가 트랜잭션을 완료하고 커밋된 결과만 응답합니다. 예외가 발생하면 트랜잭션 전체를 롤백합니다. 콜백에서 별도 트랜잭션이나 다른 데이터 소스를 사용하지 않습니다.

| 결과 | 동작 |
| --- | --- |
| `CREATED` | 처음 실행한 업무의 결과 식별자를 기록합니다. |
| `REPLAYED` | 입력의 SHA-256이 같으면 업무를 다시 실행하지 않고 최초 식별자를 반환합니다. |
| `CONFLICT` | 같은 키의 입력이 다르면 업무를 실행하지 않고 빈 결과를 반환합니다. HTTP로 제공할 때는 409로 매핑할 수 있습니다. |

## 적용 범위와 운영

- JDK 17의 JDBC API를 사용합니다. Spring에서는 같은 데이터 소스와 트랜잭션 관리자에 연결된 `JdbcTemplate`과 JDBC, MyBatis 또는 JPA 저장소를 사용합니다. H2와 PostgreSQL에서 검증합니다. 다른 DB는 세이브포인트와 고유 키 오류 코드 `23505` 지원을 확인해야 합니다.
- 동시에 같은 키를 사용하면 복합 기본 키가 실행 순서를 결정합니다. 충돌한 요청은 실패한 INSERT만 세이브포인트로 되돌리고 커밋된 결과를 조회합니다. 업무 처리 중 발생한 다른 중복 키 오류는 그대로 전파합니다.
- 소유 범위와 요청 키는 최대 128자입니다. 요청 키에는 영문자, 숫자, 밑줄, 붙임표를 사용합니다. 원문 대신 입력 해시와 최대 255자의 결과 식별자를 보관합니다. 식별자에 인증 정보나 개인정보를 넣지 않습니다. 응답 본문 전체를 재현하려면 별도 스냅샷이 필요합니다.
- 기록은 자동으로 삭제하지 않습니다. 보존 기간을 정할 때 클라이언트의 최대 재시도 기간과 지연 전달을 고려합니다. 기록을 삭제한 뒤에는 같은 키가 다시 실행될 수 있습니다.
- 외부 결제, 메일 발송 등은 DB 롤백으로 취소되지 않습니다. 외부 호출은 별도 아웃박스와 수신 측 중복 방지 정책을 사용합니다.
- 기존 `workflow_item`의 메모·보고서 HTTP 계약은 유지합니다. [공통 계약 테스트](../spring/example/core/application/src/notesTest/java/example/IdempotencyContractTest.java)에서 동시 요청, 충돌, 다른 사용자, 실패 후 재시도와 삭제 후 재시도를 확인합니다.
