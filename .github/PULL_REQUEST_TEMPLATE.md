<!-- 변경 전에 docs/development.md를 읽습니다. 해당 없는 항목은 `해당 없음`으로 남깁니다. -->

## 요약

<!-- 무엇을 왜 바꿨는지 한두 줄로 적습니다. -->

Closes #
<!-- 이슈를 닫지 않으면 Refs #로 적습니다. -->

## 변경 유형

- [ ] 기능
- [ ] 버그
- [ ] 리팩토링
- [ ] 문서·규칙
- [ ] 배포·CI

## 자체 점검

- [ ] **OpenAPI / API 계약** — `ProblemDetail`과 응답 스키마 변경 여부를 확인했고, `spring/contract/openapi.json`·`spring/contract/approvals.json`과의 드리프트가 없거나 변경 내역을 아래에 적었습니다. (해당 없으면 `해당 없음`)
- [ ] **DB / 마이그레이션** — 기존 immutable SQL(`spring/migrations/migrate.sh`·`spring/migrations/approvals/apply.sh`가 SHA-256으로 검증하는 파일과 이미 적용한 `V*.sql`)을 바꾸지 않았고, 새 변경은 Expand & Contract·동시 인덱스·하위 호환성을 확인했습니다. (해당 없으면 `해당 없음`)
- [ ] **보안·비밀값** — 토큰·키·개인정보·사설 IP·로컬 절대경로가 없고, 오류 응답과 로그에 민감값이 드러나지 않습니다.
- [ ] **검증** — 실행한 테스트·빌드와 `ArchUnit`(`LayerBoundaryTest`)·CI 결과를 아래에 적었습니다. 저장소 루트에서 후보 빌드와 독립 소비 검사를 실행합니다.

## 검증 결과

<!-- 예: ./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository, ./spring/verify-consumer.sh, LayerBoundaryTest(ArchUnit) 통과 -->

## 참고

<!-- 결정 기록(ADR), 버전·이전 안내, 후속 작업을 적습니다. -->
