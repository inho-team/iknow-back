# JDBC, MyBatis, JPA에서 등록자와 수정자를 기록하는 방법

`iknow-back-audit`은 한 행의 등록 정보와 마지막 수정 정보를 보관합니다. JDK 17만으로 동작하며 인증 방식이나 ORM에 의존하지 않습니다. 모든 변경 내역이 필요하면 별도의 이력 테이블을 사용합니다.

## 모듈 추가하기

[Maven Central](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-audit/1.4.0/)에서 감사 모듈을 가져오려면 다음과 같이 설정합니다. 공개 인터페이스에 감사 타입을 사용한다면 [예제 도메인](../spring/example/core/domain/build.gradle)처럼 `api`로 선언합니다.

```groovy
repositories {
    mavenCentral()
}

dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.4.0')
    implementation 'run.iknow.back:iknow-back-audit'
}
```

## 서비스에서 작업자와 시각 지정하기

`AuditStamp`는 한 번의 쓰기에 사용할 작업자 ID와 시각을 묶습니다. 서비스가 인증한 사용자 ID 또는 배치 작업 ID를 전달합니다. 요청 본문에서 작업자와 시각을 받지 않습니다. `Clock`은 서비스가 주입하거나 `iknow-back-clock` 빈을 사용합니다.

```java
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;

var stamp = AuditStamp.now(actorId, clock);
store.insert(new Note(10, "초안"), stamp);
AuditInfo audit = store.findAuditById(10).orElseThrow();
String creator = audit.created().actor();

var edit = AuditStamp.now(editorId, clock);
boolean changed = store.update(new Note(10, "수정본"), edit);
```

| 열 | 등록할 때 | 수정할 때 |
| --- | --- | --- |
| `created_by`, `created_at` | 등록자와 등록 시각을 기록합니다. | 원래 값을 보존합니다. |
| `updated_by`, `updated_at` | 등록 정보와 같은 값을 기록합니다. | 본문과 함께 수정자와 수정 시각을 갱신합니다. |

- 작업자 ID는 최대 128자입니다. 빈 값과 양끝 공백, 제어 문자는 허용하지 않습니다. 기존 예제의 `save(note)`는 호환성을 위해 `system`과 시스템 UTC 시계를 사용합니다. 사용자 작업은 `insert(note, stamp)`를 사용합니다.
- 시각은 `Instant`로 표현하고 마이크로초 미만을 버립니다. 직접 도메인 모델에 감사 정보를 넣을 때는 `AuditInfo.initial(stamp)`로 생성하고 `audit.modified(edit)`로 새 값을 만듭니다. 현재 수정 시각보다 이른 값을 전달하면 예외가 발생합니다.
- 예제의 `update`는 대상 행이 없거나 요청 시각이 저장된 수정 시각보다 이르면 `false`를 반환합니다. 같은 시각은 허용합니다. 동시 편집 충돌을 모두 감지해야 한다면 별도의 버전 열과 비교 조건을 사용합니다.
- [JDBC](../spring/example/storage/jdbc/src/notes/java/example/storage/jdbc/JdbcNoteStore.java)와 [MyBatis](../spring/example/storage/mybatis/src/notes/java/example/storage/mybatis/NoteMapper.java)는 수정 시각 조건을 UPDATE 문에 넣습니다. [JPA](../spring/example/storage/jpa/src/notes/java/example/storage/jpa/JpaNoteStore.java)는 1.6.0 후보부터 Querydsl로 수정 시각 조건을 UPDATE 문에 넣습니다. 세 구현 모두 호출자의 트랜잭션에서 본문과 감사 정보를 함께 처리합니다.

## 기존 테이블에 적용하기

[독립 예제 스키마](../spring/example/core/application/src/storage/resources/schema.sql)는 새 데이터베이스에 사용합니다. 기존 테이블에서는 먼저 네 열을 NULL 허용 상태로 추가하고 모든 쓰기 경로가 값을 기록하도록 배포합니다. 기존 데이터는 신뢰할 수 있는 원본 기록으로 채웁니다. 원본이 없다면 미상 값의 처리 기준을 정하고 실제 사용자나 등록 시각을 임의로 추정하지 않습니다. 누락된 값과 시각 역전이 없는지 확인한 뒤 NOT NULL과 시각 검사 제약을 적용합니다.

예제에서 감사 정보가 적용되는 테이블은 `example_note`입니다. 업무용 메모 API와 `workflow_item` 스키마는 그대로 유지합니다. [공통 테스트](../spring/example/core/application/src/notesTest/java/example/NoteStoreContractTest.java)는 등록 정보 보존, 시각 역전, 트랜잭션 사이의 수정과 롤백을 검증합니다.
