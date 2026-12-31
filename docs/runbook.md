# 장애 대응

## 첫 5분

- 0~1분에 대상 버전·영역과 /health, /ready, 경보를 대조한다.
- 1~2분에 장애 인스턴스를 제외하고 직전 검증 태그와 SHA256SUMS, 복원 가능 시점을 확보한다.
- 2~3분에 requestId, trace.id로 로그를 연결하고 BFF 재시도와 DB 대기 시간을 본다. 토큰·비밀번호는 기록하지 않는다.
- 3~4분에 영향을 받는 기능만 끄거나 아래 롤백 절차를 적용한다. example.workflows.worker, registration, cleanup 설정은 각각 별도 키로 false를 적용한 뒤 순차 재배포한다.
- 4~5분에 시각·영향·조치·다음 공지 시각을 기록하고 담당자에게 알린다.

복귀 전 검증된 직전 태그의 파일에 sha256sum -c SHA256SUMS를 실행한다. 스키마와 해시를 읽을 수 있는 버전만 선택한다. 트래픽 일부로 /ready와 실제 요청을 확인한 뒤 늘린다.

| 증상 | 확인 명령·지표 | 우선 조치 | 롤백 | 에스컬레이션 |
| --- | --- | --- | --- | --- |
| DB 연결 불가, 지연 | /health 200과 /ready 503, pg_stat_activity의 wait_event, Hikari pending | 신규 유입을 줄이고 풀과 DB 한도 확인 | 직전 연결 설정과 검증 태그 복원 | DBA |
| 이관 실패·중단 | SELECT version,digest FROM workflow_migration, pg_index.indisvalid | 재배포 중지, [이관 복구](migrations.md) | 구 앱 호환 확인 후 복귀, 파괴 변경은 별도 DB 복원 | DBA와 릴리스 책임자 |
| 워커·큐 적체 | SELECT count(*) FROM workflow_item WHERE kind='job' AND current_value='queued', report_failed 로그 | 신규 제출 제한, 원본·잠금 확인 | worker=false로 멈춘 뒤 직전 워커 복원 | 업무 서비스 담당 |
| 5xx 급증 | http_server_requests_seconds_count와 요청 ID | 실패 버전 격리 | 직전 검증 태그로 순차 전환 | 당직 개발자 |
| 429 홍수 | rate_limit 로그의 scope와 Retry-After, BFF 헤더 | 과도한 재시도 차단, 필요시 registration=false | 신뢰 프록시 설정 원복, 한도 전체 삭제 금지 | 보안 담당 |
| 삭제·보존 이상 | retention_hold와 completed_at, 정리 로그·백업 목록 | 전 인스턴스 cleanup=false, 보존 타이머 중지 | 격리 DB에서 복원·차이 검증 후 선별 복구 | 데이터 책임자 |

## 리허설 기록

릴리스 전 또는 6개월마다 날짜 / 시나리오 / 소요 시간 / 발견과 후속 담당자를 기록한다.
