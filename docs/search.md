# 검색 조건과 복합 커서

`iknow-back-search`는 정렬과 시간 범위를 검증하고 조회 조건이 같은 페이지끼리 연결합니다. [페이징 모듈](pagination.md)을 전이 의존성으로 제공합니다. 1.8.0은 로컬 후보입니다. [후보 저장소](spring.md#후보-버전-검증)를 준비한 뒤 필요한 모듈을 추가합니다.

```groovy
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.8.0')
    implementation 'run.iknow.back:iknow-back-search'
}
```

## 주제별 메모 조회

```java
var order = SortOrder.parse(NoteSearch.Field.class, "topic", "asc");
var criteria = new NoteSearch(Optional.empty(), TimeRange.all(), order);
var request = SearchRequest.<NoteSearch, Note>numbered(criteria, 1, 20);
var first = store.search(request);
var next = request.nextCursor(first, note -> note)
        .map(cursor -> store.search(SearchRequest.after(cursor, 20)));
```

- `SortOrder`는 서비스가 정의한 enum 상수와 ASC, DESC만 받습니다. 외부 필드명을 SQL에 삽입하지 않습니다. [예제](../spring/example/core/domain/src/notes/java/example/domain/NoteSearch.java)는 ID 또는 TOPIC을 허용합니다.
- 주제는 완전 일치 조건입니다. 비어 있는 Optional은 제한을 두지 않습니다. `TimeRange`는 등록 시각을 시작 이상, 종료 미만으로 제한합니다. 데이터베이스 정밀도보다 세밀한 시각이나 역전된 범위는 거부합니다.
- 동일한 주제 안에서 ID를 같은 방향으로 정렬합니다. 오름차순에서 다음 페이지 조건은 `topic > ? OR (topic = ? AND id > ?)`입니다. 내림차순은 두 비교를 모두 반대로 적용합니다. 번호 조회와 커서 조회는 같은 정렬 순서를 사용합니다.
- 커서는 직전 페이지 마지막 행의 정렬값과 ID, 원래 조회 조건을 보관합니다. 불변 값 타입으로 조건과 키를 정의합니다. 이 커서는 서버 내부 타입입니다. 외부에 그대로 노출하지 않고 요청마다 권한과 소유 범위를 다시 확인합니다.
- 같은 DB의 고정된 데이터를 기준으로 순서를 검증합니다. 서로 다른 DB의 문자열 정렬 규칙이 다르면 순서가 달라질 수 있습니다. 페이지를 읽는 사이에 정렬값이 변경되면 행이 빠지거나 다시 보일 수 있습니다.

[계약 테스트](../spring/example/core/application/src/notesTest/java/example/SearchContractTest.java)는 세 어댑터에서 삭제된 행을 제외하고 동일한 정렬값을 가진 행을 페이지 경계에 배치합니다. 모든 페이지의 ID를 예상 목록과 비교합니다.
