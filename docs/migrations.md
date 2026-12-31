# PostgreSQL 스키마 변경

기존 v1~v3 SQL과 경로는 고정한다. v1은 v2 체크섬에 포함된다. 온라인 이관의 출발점은 v3이며 이전 버전은 정비 창에서 올린다. 기존 psql 이력과 잠금을 유지하면 Flyway의 별도 이력 기준점, 신규 런타임 의존성, 기존 체크섬 변환이 필요 없다. 운영 앱의 SQL 자동 초기화는 끈다.

1. **Expand** 단계에서 `spring/migrations/versions/V4__description.sql`부터 연속 번호를 사용한다. 파일당 재시도 가능한 변경 한 개만 둔다. nullable 열 또는 기본값이 있는 열을 추가한다. 구·신 앱 모두 새 열 없이 읽을 수 있어야 한다. 인덱스는 트랜잭션 밖에서 CREATE INDEX CONCURRENTLY로 추가한다. 전 단계에 세션 advisory lock, lock_timeout 5초와 statement_timeout 60초를 적용한다. 별도 신규 설치용 SQL과 storage.properties도 갱신한다.
2. **Backfill**은 별도 배치에서 기본키 순서로 한 번에 최대 500행을 잠그고 키와 미처리 조건으로 갱신한다. 배치마다 커밋하고 지연·복제 지표가 악화되면 중지한다. 같은 조건으로 재개한다.
3. **Switch** 전에 구 앱과 신 앱을 확장 스키마에서 검증하고 신 앱 트래픽을 늘린다. 구 앱 제거와 백필 검증 후 새 열만 사용한다.
4. **Contract**는 최소 다음 릴리스까지 미룬다. 삭제·이름/타입 변경·NOT NULL 강제는 별도 정비 창을 잡고 첫 줄에 `-- contract: docs/upgrading/1.3.0.md`처럼 실제 복구 안내 경로를 명시한다. CI의 정적 검사는 검토 보조 수단이다. 저장 프로시저나 동적 SQL로 DDL을 숨기지 않는다.

## 중단 및 복구

- 대상과 권한을 확인하고 pg_dump -Fc 백업을 빈 DB에 pg_restore --exit-on-error로 복원해 건수와 주요 키를 대조한다.
- Expand 실패 시 구 앱을 유지한다. v4부터 이력 기록 전 DDL이 커밋될 수 있다. pg_index.indisvalid와 pg_get_indexdef를 대조하고 잘못되거나 미완성인 신규 인덱스만 승인 후 DROP INDEX CONCURRENTLY로 제거하고 재실행한다. 기존 파일이나 이력 체크섬을 덮어쓰지 않는다.
- Backfill은 멈추고 처리한 키 범위를 확인한다. Switch는 양쪽 데이터가 여전히 호환되는 동안 직전 앱으로 복귀한다.
- Contract 이후에는 쓰기를 차단하고 백업 복원본에 이후 변경을 재생·대조한 뒤 복구 DB와 이전 앱으로 전환한다. 기존 DB를 보존한다.

`python3 spring/migrations/lint.py`, `spring/migrations/test.sh`, `sh spring/migrations/compatibility.sh`로 검사한다. 마지막 두 명령은 폐기 가능한 *_test DB만 사용한다. 호환 검사는 fixtures/migration에 보관한 이전 버전과 현재 코드의 WorkflowTest를 독립 스키마에서 실행한다.
