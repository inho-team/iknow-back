# 조직별 메모 접근 제어

`run.iknow.back:iknow-back-tenant`는 인증된 사용자와 조직 UUID, 서버의 권한 조회 함수를 묶습니다. [1.10.0 후보](upgrading/1.10.0.md)부터 사용합니다. 라이브러리는 인증이나 SQL 변환을 수행하지 않습니다.

```java
var scope = new TenantScope(organizationId, authenticatedUser, membership::allowed);
var tenantId = scope.require(TenantScope.Access.WRITE);
```

서버가 검증한 사용자와 권한 조회 함수를 주입합니다. 권한이 없으면 기본적으로 SecurityException이 발생합니다. 예제는 HTTP 오류 처리에 맞춰 WorkflowFailure를 발생시킵니다. 요청 본문에서 권한 객체를 역직렬화하거나 요청 사이에 저장하지 않습니다.

## 예제의 격리 범위

조회와 변경에 쓰는 객체는 생성할 때와 SQL에 조직 ID를 전달할 때 모두 권한을 검사합니다. 권한 조회 함수는 여러 번 호출될 수 있으므로 부수 효과가 없어야 합니다.

- [WorkflowAccess.tenant](../spring/example/features/shared/src/main/java/example/shared/WorkflowAccess.java)는 인증 토큰과 조직 헤더 한 개를 요구합니다. 조직이 누락되거나 중복되면 거부합니다. 읽기 요청으로 받은 범위에서는 쓰기를 차단합니다.
- [TenantNotes](../spring/example/core/application/src/notes/java/example/TenantNotes.java)는 각 서비스 호출에서 권한을 다시 조회합니다. 재요청 결과를 읽기 전에도 쓰기 권한을 확인합니다. V8에서 사용자는 scope_id로, 조직 UUID는 작업 이름의 고정 접두사 뒤에 구분해 저장합니다.
- JDBC, MyBatis, JPA 구현은 V9의 복합 기본 키와 조직 조건을 사용합니다. 목록은 마지막 ID 다음부터 최대 100개를 반환합니다. 수정·삭제·복구는 조직과 ID, 예상 버전, 삭제 상태가 모두 맞을 때 한 건을 갱신합니다.
- 기존 개인 메모와 HTTP 경로는 유지합니다. 조직용 예제는 서비스 계층까지 제공합니다. 새 HTTP 경로를 연결할 때는 인증된 범위만 넘겨야 합니다. DB 자체의 행 수준 보안은 별도로 구성해야 합니다.

[저장 계약 테스트](../spring/example/core/application/src/notesTest/java/example/TenantContractTest.java)와 [인증 경계 테스트](../spring/example/core/application/src/reportsTest/java/example/shared/TenantAccessTest.java)를 함께 확인합니다.
