# JDBC, MyBatis, JPA에서 낙관적 잠금 사용하기

두 사용자가 같은 메모를 읽고 서로 다른 내용을 저장하면 먼저 성공한 변경만 반영합니다. 수정 시각이 같아도 두 번째 요청은 이전 버전을 사용하므로 실패합니다. `iknow-back-optimistic-lock`은 JDK 17과 [감사 정보 모듈](audit.md)을 사용합니다. 데이터베이스 갱신은 저장 어댑터에서 구현합니다.

1.6.0은 로컬 후보 버전입니다. [후보 저장소](spring.md#후보-버전-검증)를 준비하고 다음 의존성을 추가합니다. 공개 인터페이스에 이 타입을 사용하면 `api`로 선언합니다.

```groovy
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.6.0')
    implementation 'run.iknow.back:iknow-back-optimistic-lock'
}
```

## 편집과 저장

`OptimisticStore<ID, T>`의 `findVersioned`는 한 쿼리에서 값과 버전을 읽어 `Versioned<T>`로 반환합니다. 편집 화면에 그 버전을 전달하고 저장할 때 같은 값을 돌려받습니다.

```java
Versioned<Note> snapshot = store.findVersioned(id).orElseThrow();
Note edited = new Note(id, newTopic);
boolean saved = store.updateIfVersion(edited, snapshot.version(), AuditStamp.now(actor, clock));
```

저장 직전에 버전을 다시 읽어서 대체하면 다른 사용자의 변경을 덮어쓸 수 있습니다. 실패하면 최신 상태를 다시 조회해 사용자가 변경 내용을 비교하고 다시 저장하도록 합니다. `Versioned.next`는 성공 후의 값을 계산할 때만 사용합니다. 트랜잭션이 롤백되면 계산한 값도 폐기합니다.

## 삭제와 복구

[예제 포트](../spring/example/core/domain/src/notes/java/example/domain/NoteStore.java)는 `OptimisticSoftDeleteStore<ID>`도 구현합니다. 일반 조회에는 활성 행만 나타납니다. 복구할 때는 권한을 확인한 뒤 `findVersionedDeletion`으로 삭제자, 삭제 시각과 버전을 함께 읽습니다.

| 메서드 | 기대하는 상태 | 성공 후 상태 |
| --- | --- | --- |
| `updateIfVersion` | 활성 | 내용을 수정하고 활성 상태를 유지합니다. |
| `softDeleteIfVersion` | 활성 | 행을 숨기고 삭제자와 삭제 시각을 기록합니다. |
| `restoreIfVersion` | 삭제 | 행을 다시 표시하고 복구자와 복구 시각을 기록합니다. |

새 행의 버전은 0입니다. 성공할 때마다 내용이 같더라도 버전을 1씩 올립니다. 삭제와 복구도 같은 카운터를 사용합니다. 행이 없거나 상태 또는 버전이 다르거나 요청 시각이 마지막 수정 시각보다 이르면 변경 없이 `false`를 반환합니다. 데이터베이스 오류는 예외로 전달됩니다. 기존 `update`, `softDelete`, `restore`도 버전을 올리지만 기대 버전을 검사하지 않으므로 사용자 편집에는 조건부 메서드를 사용합니다.

## 저장 어댑터

[기존 테이블 적용 순서](upgrading/1.6.0.md)에 따라 버전 열을 먼저 추가합니다. 수정 쿼리의 예시는 다음과 같습니다.

```sql
UPDATE example_note
SET topic = ?, updated_by = ?, updated_at = ?, version = version + 1
WHERE id = ? AND deleted = FALSE AND updated_at <= ? AND version = ?;
```

[JDBC](../spring/example/storage/jdbc/src/notes/java/example/storage/jdbc/JdbcNoteStore.java)와 [MyBatis](../spring/example/storage/mybatis/src/notes/java/example/storage/mybatis/NoteMapper.java)는 조건에 맞는 행을 한 번에 갱신합니다. [JPA](../spring/example/storage/jpa/src/notes/java/example/storage/jpa/JpaNoteStore.java)는 Querydsl의 일괄 갱신을 사용합니다. 이 경로에서는 `@Version`의 자동 처리가 적용되지 않으므로 버전 조건과 증가식을 직접 지정합니다. 영속성 컨텍스트에 남은 엔티티의 값을 재사용하지 않도록 조회 결과를 직접 매핑합니다.

[공통 계약 테스트](../spring/example/core/application/src/notesTest/java/example/OptimisticLockContractTest.java)는 동시 수정, 오래된 요청, 삭제 후 복구와 롤백을 검사합니다. 별도 업무 예제의 `workflow_item.revision`과 HTTP API는 그대로 유지합니다.
