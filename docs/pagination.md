# JDBC, MyBatis, JPA에서 같은 방식으로 목록을 조회하는 방법

`iknow-back-pagination`은 JDK 17만으로 동작합니다. [Maven Central의 1.3.0 모듈](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-pagination/1.3.0/)을 사용하려면 다음 설정을 추가합니다. 공통 요청과 결과를 다른 모듈의 공개 인터페이스에 노출할 때는 [예제 도메인](../spring/example/core/domain/build.gradle)처럼 `api`로 선언합니다.

```groovy
repositories { mavenCentral() }
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.3.0')
    implementation 'run.iknow.back:iknow-back-pagination'
}
```

## 페이지 번호로 이동하거나 다음 목록을 읽습니다

[NoteStore](../spring/example/core/domain/src/notes/java/example/domain/NoteStore.java)의 `pageByTopic`은 주제가 정확히 일치하는 메모를 ID 오름차순으로 반환합니다. 기존 `findByTopic`은 계속 전체 목록을 반환합니다.

```java
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

// 첫 페이지에서 최대 20건을 읽습니다.
Slice<Note> first = store.pageByTopic(topic, PageRequest.numbered(1, 20));

// 페이지 번호를 직접 지정할 수 있습니다.
Slice<Note> third = store.pageByTopic(topic, PageRequest.numbered(3, 20));

// 같은 주제에서 마지막으로 표시한 ID 다음부터 이어 읽습니다.
var next = first.nextCursor(Note::id)
        .map(id -> store.pageByTopic(topic, PageRequest.after(id, 20)));
```

- 페이지 번호는 1부터 시작합니다. 크기는 1~100건이며 범위를 벗어나거나 시작 위치가 `Integer.MAX_VALUE`를 초과하면 `IllegalArgumentException`이 발생합니다.
- `items()`는 변경할 수 없는 목록입니다. 마지막 페이지에서는 `hasNext()`가 거짓이고 `nextCursor`가 빈 `Optional`을 반환합니다. 결과 범위를 지나면 빈 목록을 반환합니다.
- 특정 페이지로 바로 이동하려면 번호를 사용합니다. 조회 사이에 앞쪽 데이터가 바뀔 수 있다면 커서로 이어 읽습니다. 커서는 조회 시점의 전체 데이터를 고정하지 않습니다.
- 커서로 이어 읽을 때는 필터와 정렬 순서를 유지합니다. 중복되는 값으로 정렬한다면 고유 ID까지 포함한 복합 키를 사용하고 조회 조건에도 같은 순서를 적용합니다.

## 저장소에서 조회 범위를 제한합니다

[JdbcTemplate](../spring/example/storage/jdbc/src/notes/java/example/storage/jdbc/JdbcNoteStore.java)과 [MyBatis](../spring/example/storage/mybatis/src/notes/java/example/storage/mybatis/NoteMapper.java)는 SQL에 조회 범위를 바인딩합니다. [JPA](../spring/example/storage/jpa/src/notes/java/example/storage/jpa/JpaNoteStore.java)는 Querydsl의 `offset`과 `limit`을 사용합니다.

번호 조회에서는 `offset()`만큼 건너뜁니다. 커서 조회에서는 `id > 마지막 ID`를 적용하며 시작 위치는 0입니다. 두 방식 모두 `fetchLimit()`으로 요청 크기보다 한 건 더 읽고 `request.slice(rows)`로 결과를 만듭니다. 추가 행은 다음 페이지 여부를 판단하는 데만 씁니다. 전체 건수나 총 페이지 수를 위한 별도 집계 쿼리는 실행하지 않습니다.

예제의 `example_note` 테이블에는 `(topic, id)` 인덱스가 있습니다. [공통 계약 테스트](../spring/example/core/application/src/notesTest/java/example/NoteStoreContractTest.java)는 세 저장 방식에서 같은 경계 조건과 중간 삽입을 검사합니다.
