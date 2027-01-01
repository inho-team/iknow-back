# JDBC, MyBatis, JPA에서 논리 삭제와 복구하기

`iknow-back-soft-delete`는 행을 유지하면서 일반 조회와 수정에서 제외하는 규칙을 제공합니다. [Maven Central](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-soft-delete/1.5.0/)에서 1.5.0을 가져오려면 다음과 같이 설정합니다.

```groovy
repositories {
    mavenCentral()
}

dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.5.0')
    implementation 'run.iknow.back:iknow-back-soft-delete'
}
```

공개 포트에서 타입을 노출하면 [예제 도메인](../spring/example/core/domain/build.gradle)처럼 `api`로 선언합니다. JDK 17과 [감사 정보 모듈](audit.md)을 사용합니다. ORM이나 인증 구현에는 의존하지 않습니다.

## 저장소 계약

[NoteStore](../spring/example/core/domain/src/notes/java/example/domain/NoteStore.java)는 `SoftDeleteStore<Long>`을 확장합니다. 삭제와 복구 권한은 호출하는 서비스에서 검사하고, 인증된 사용자 ID와 서비스의 시계로 `AuditStamp`를 만듭니다.

```java
boolean changed = store.softDelete(id, AuditStamp.now(actorId, clock));
Optional<AuditStamp> deletion = store.findDeletionById(id);
```

복구 요청에서는 `store.restore(id, AuditStamp.now(actorId, clock))`를 호출합니다.

| 작업 | 처리 규칙 |
| --- | --- |
| `softDelete` | 활성 행만 삭제 상태로 바꾸고 삭제자와 시각을 마지막 수정 정보에 기록합니다. |
| `restore` | 삭제된 행만 복구하고 복구자와 시각으로 마지막 수정 정보를 교체합니다. 등록 정보와 내용은 유지합니다. |
| `findDeletionById` | 현재 삭제된 행의 삭제자와 시각만 반환합니다. 활성 행이나 없는 행은 빈 값을 반환합니다. |

대상이 없거나 상태가 이미 같거나 요청 시각이 마지막 수정 시각보다 이르면 변경 없이 `false`를 반환합니다. 같은 시각의 상태 변경은 허용합니다. 시각만으로 요청 순서를 구분할 수 없는 서비스는 별도의 버전 조건을 둡니다. 삭제 중에는 내용과 감사 정보를 일반 조회에서 숨기고 수정을 차단합니다. 복구 뒤에도 삭제 이력이 필요하면 같은 트랜잭션에서 이력 테이블에 기록합니다.

## 저장 방식별 적용

의존성을 추가해도 기존 쿼리는 자동으로 바뀌지 않습니다. 예제는 감사 열이 있는 `example_note`에 다음 열을 추가합니다.

```sql
ALTER TABLE example_note ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;
```

단건, 목록, 건수와 페이징 쿼리에 `deleted = FALSE`를 적용합니다. 정렬과 페이지 범위 계산 전에 필터링해야 삭제된 행이 한 페이지의 자리를 차지하지 않습니다. 삭제한 행의 기본 키와 고유 키는 그대로 남습니다.

- [JDBC](../spring/example/storage/jdbc/src/notes/java/example/storage/jdbc/JdbcNoteStore.java)와 [MyBatis](../spring/example/storage/mybatis/src/notes/java/example/storage/mybatis/NoteMapper.java)는 현재 상태와 수정 시각을 한 UPDATE의 조건으로 검사합니다. MyBatis 예제는 트랜잭션 안에서 같은 쿼리를 다시 실행할 때 이전 결과를 재사용하지 않도록 로컬 캐시 범위를 STATEMENT로 설정합니다.
- [JPA](../spring/example/storage/jpa/src/notes/java/example/storage/jpa/JpaNoteStore.java)는 행을 잠그고 최신 상태를 읽은 뒤 `SoftDeleteState.softDelete` 또는 `restore`가 반환한 새 상태를 적용합니다. 빈 값이면 변경하지 않습니다. 조회 시에는 Querydsl로 필요한 열을 직접 읽습니다.

[공통 계약 테스트](../spring/example/core/application/src/notesTest/java/example/SoftDeleteContractTest.java)는 세 저장 방식에서 복구, 롤백, 다른 트랜잭션의 삭제, 번호와 커서 페이징을 검증합니다. 예제의 업무용 `workflow_item`과 HTTP API에는 변경이 없습니다.
