# 변경 기록

## 미출시 · 1.10.0 후보

- 소스와 1.10.0 후보부터 [Apache License 2.0](LICENSE)을 적용합니다. 기존 배포본의 조건은 변경하지 않습니다.
- JDBC, MyBatis, JPA에서 조직별 메모와 재요청을 격리하는 `iknow-back-tenant`를 추가했습니다. [업그레이드 안내](docs/upgrading/1.10.0.md)에 따라 V9를 적용합니다.

## 1.9.0

[Maven Central 배포 파일](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-bom/1.9.0/)의 [체크섬](spring/SHA256SUMS-1.9.0)을 검증했습니다. 1.6.0부터 1.8.0까지의 후보 기능은 1.9.0에 함께 배포했습니다.

- `iknow-back-webflux`를 추가했습니다. WebFlux 서비스에서 MVC와 같은 오류 응답과 요청 ID를 사용하고, 보안 체인의 401·403도 같은 형식으로 쓸 수 있습니다. [사용 안내](docs/webflux.md)
- `iknow-back-security-headers`가 WebFlux를 지원합니다. Spring Security나 서비스가 정한 헤더는 유지합니다.
- 이미 보안 헤더를 켠 WebFlux 서비스는 [업그레이드 안내](docs/upgrading/1.9.0.md)를 확인합니다.

### 1.8.0 후보에서 추가한 기능

- `iknow-back-search`를 추가했습니다. 정렬 필드와 시간 범위를 검증하고 검색 조건과 정렬값을 커서에 담습니다. [업그레이드 안내](docs/upgrading/1.8.0.md)를 참고합니다.

### 1.7.0 후보에서 추가한 기능

- `iknow-back-idempotency`를 추가했습니다. JDBC, MyBatis, JPA 예제에서 같은 요청을 반복해도 최초 결과 식별자를 반환합니다. 요청 키가 같고 입력이 다르면 충돌을 반환합니다.
- V8에서 요청 기록 테이블을 추가합니다. [업그레이드 안내](docs/upgrading/1.7.0.md)를 참고합니다.

### 1.6.0 후보에서 추가한 기능

- `iknow-back-optimistic-lock`을 추가했습니다. JDBC, MyBatis, JPA 예제에서 수정·논리 삭제·복구 시 조회한 버전을 검사할 수 있습니다.
- 기존 메모는 V7에서 버전 0으로 시작합니다. [업그레이드 안내](docs/upgrading/1.6.0.md)를 참고합니다.

## 1.5.0

[Maven Central 배포 파일](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-bom/1.5.0/)의 [체크섬](spring/SHA256SUMS-1.5.0)을 검증했습니다.

- `iknow-back-soft-delete`를 추가했습니다. JDBC, MyBatis, JPA 예제에서 삭제한 행을 일반 조회와 페이징에서 제외하고 복구할 수 있습니다.
- 기존 예제 테이블의 변경 사항은 [업그레이드 안내](docs/upgrading/1.5.0.md)를 참고합니다.

## 1.4.0

[Maven Central 배포 파일](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-bom/1.4.0/)의 [체크섬](spring/SHA256SUMS-1.4.0)을 검증했습니다.

- `iknow-back-audit`을 추가했습니다. JDBC, MyBatis, JPA에서 등록 정보와 마지막 수정 정보를 관리합니다.
- 독립 예제에 감사 열 네 개를 추가했습니다. [업그레이드 안내](docs/upgrading/1.4.0.md)를 참고합니다.

## 1.3.0

[Maven Central 배포 파일](https://repo.maven.apache.org/maven2/run/iknow/back/iknow-back-bom/1.3.0/)의 [체크섬](spring/SHA256SUMS-1.3.0)을 검증했습니다.

### 추가
- `iknow-back-pagination`으로 페이지 번호와 커서 기반 조회를 지원합니다. JDBC, MyBatis, JPA 예제에 같은 조회 계약을 적용했습니다.
- 독립 예제에서 `-Pstorage=jdbc`로 Spring JDBC 저장 모듈을 선택할 수 있습니다.
- Maven Central용 POM과 Javadoc을 생성하고 서명한 번들의 체크섬을 검증합니다.

## 1.2.0

[배포 파일 체크섬](spring/SHA256SUMS-1.2.0)을 확인할 수 있습니다.

- Web MVC 오류 계약, 요청 ID 로그 연결과 JSON 상한을 제공합니다.
- API용 CSP, Referrer-Policy, HTTPS용 HSTS를 추가합니다.
- 런타임 SBOM 및 라이선스 검사와 워크플로 운영 지표를 추가합니다.

## 1.1.0

[발행 체크섬](spring/SHA256SUMS-1.1.0)으로 검증한 배포 기준입니다.
