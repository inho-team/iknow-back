# 관측성과 외부 호출

| 신호 | 확인 방법 | 제안 보존 기간 |
| --- | --- | --- |
| 요청 추적 | requestId와 event=rate_limit의 scope, bucket, retrySeconds | 접근 제한 로그 14일 |
| 한도 거부 | iknow.rate_limit.rejected의 scope별 증가량 | 30일 |
| 보고서 | iknow.report.jobs의 result와 report_failed 사유, 작업 ID | 지표 30일, 로그 14일 |
| 정리 | iknow.cleanup.deleted의 kind별 삭제 건수 | 30일 |
| 상태 | /health 프로세스와 /ready DB 준비 여부 | 상태 이력 30일 |

Micrometer 레지스트리가 없으면 카운터는 동작하지 않습니다. 지표 태그에 사용자 ID나 요청 ID를 넣지 않습니다. 로그의 개인정보 제외 규칙은 [보안 기준](security.md)을 따릅니다. 큐 적체는 별도 알림으로 다룹니다.

외부 HTTP 호출은 연결 1초, 전체 3초를 초기 예산으로 둡니다. 남은 예산 안에서 조회의 일시적 연결 실패나 502·503·504에 한해 지터를 두고 한 번 재시도합니다. Retry-After를 우선하며 기한을 넘으면 호출자에게 실패를 반환합니다. 쓰기는 서버가 멱등 키를 보장할 때만 같은 키와 본문으로 재전송합니다.
