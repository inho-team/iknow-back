# Spring Boot 라이브러리

서비스 디렉터리와 모듈별 의존 방향은 [QAID 기반 멀티모듈 구조](spring-modules.md)에 정리했습니다.

소비 서비스는 필요한 모듈을 의존성에 추가합니다. BOM은 아래 라이브러리의 버전만 관리합니다. Spring Boot 버전과 웹 서버는 소비 서비스가 선택합니다.

| Maven 좌표 | 이전 배포 | 현재 배포 | 동작 |
| --- | --- | --- | --- |
| `run.iknow.back:iknow-back-bom` | 1.5.0 | 1.9.0 | 라이브러리 11개의 버전을 1.9.0으로 맞춥니다. |
| `run.iknow.back:iknow-back-soft-delete` | 1.5.0 | 1.9.0 | JDBC, MyBatis, JPA에서 [논리 삭제와 복구](soft-delete.md)를 처리하는 규칙을 제공합니다. |
| `run.iknow.back:iknow-back-audit` | 1.5.0 | 1.9.0 | JDBC, MyBatis, JPA에서 [등록 정보와 마지막 수정 정보](audit.md)를 관리합니다. |
| `run.iknow.back:iknow-back-pagination` | 1.5.0 | 1.9.0 | [페이지 번호와 커서 조회](pagination.md)에 필요한 요청과 결과 타입을 제공합니다. |
| `run.iknow.back:iknow-back-clock` | 1.5.0 | 1.9.0 | `iknow.clock.enabled=true`이면 `java.time.Clock` 빈을 제공합니다. 서비스가 등록한 시계가 우선합니다. 기본 시간대는 UTC이며 `iknow.clock.zone=Asia/Seoul`처럼 변경할 수 있습니다. |
| `run.iknow.back:iknow-back-security-headers` | 1.5.0 | 1.9.0 | 서블릿과 WebFlux 앱에서 `iknow.security-headers.enabled=true`이면 응답에 `X-Content-Type-Options: nosniff`와 `X-Frame-Options: DENY`를 설정합니다. 서비스가 `iknowSecurityHeaders`라는 빈을 제공하면 그 빈을 사용합니다. |
| `run.iknow.back:iknow-back-actuator` | 1.5.0 | 1.9.0 | Spring Boot Actuator starter를 런타임 의존성으로 제공합니다. |
| `run.iknow.back:iknow-back-web-mvc` | 1.5.0 | 1.9.0 | Spring MVC 앱에서 `iknow.problem-details.enabled=true`이면 오류를 RFC 9457 문제 응답으로 씁니다. `iknow.request-id.enabled=true`이면 요청마다 `X-Request-Id`를 정하고 로그의 MDC `requestId`에 넣습니다. [오류 응답과 요청 ID](#오류-응답과-요청-id) |
| `run.iknow.back:iknow-back-webflux` | 미포함 | 1.9.0 | [WebFlux 오류 응답과 요청 ID](webflux.md)를 제공합니다. |
| `run.iknow.back:iknow-back-search` | 미포함 | 1.9.0 | [검색 조건과 복합 커서](search.md)를 검증합니다. |
| `run.iknow.back:iknow-back-idempotency` | 미포함 | 1.9.0 | [멱등성](idempotency.md)을 위해 최초 요청의 결과를 기록합니다. |
| `run.iknow.back:iknow-back-optimistic-lock` | 미포함 | 1.9.0 | [낙관적 잠금](optimistic-lock.md)으로 버전 충돌을 확인합니다. |

1.10.0 후보 BOM은 [테넌트 격리](tenant.md)를 위한 `run.iknow.back:iknow-back-tenant`를 관리합니다. [1.10.0 업그레이드 안내](upgrading/1.10.0.md)를 참고합니다.

[1.9.0 업그레이드 안내](upgrading/1.9.0.md)

[1.5.0 업그레이드 안내](upgrading/1.5.0.md)

[1.4.0 업그레이드 안내](upgrading/1.4.0.md)

[1.3.0 업그레이드 안내](upgrading/1.3.0.md)

시계와 응답 헤더 속성은 기본적으로 꺼져 있습니다. 응답 헤더는 인증이나 인가를 수행하지 않습니다. 소비 앱은 서비스의 보안 정책과 공개 경로를 직접 정의합니다. 이 저장소의 독립 예제는 두 모듈을 Maven 좌표로 가져오며, 모든 설정 조합에서 `GET /health`에 HTTP 200과 JSON `{"status":"ok"}`를 반환합니다. [소비 예제](../spring/example/core/application/build.gradle)

## 오류 응답과 요청 ID

[Spring OpenAPI 3.1 명세](../spring/contract/openapi.json)는 네 기능을 모두 켠 예제의 직접 호출 계약입니다. 오류 본문은 `iknow.problem-details.enabled=true`, 요청 ID는 `iknow.request-id.enabled=true`일 때 적용됩니다.

`iknow-back-web-mvc`는 서비스마다 다르게 만들던 오류 응답을 프론트엔드의 `BffError.problem`과 같은 형식으로 맞춥니다. 두 기능은 기본적으로 꺼져 있으며 각각 켤 수 있습니다.

```properties
iknow.problem-details.enabled=true
iknow.request-id.enabled=true
# BFF처럼 신뢰하는 호출자만 접근할 수 있을 때 true(기본값)를 유지합니다.
iknow.request-id.trust-incoming=true
# correlation 설정이 비어 있으면 기본 로그에 requestId를 표시합니다.
```

모든 오류는 `Content-Type: application/problem+json`과 `title`, `status`, `detail`, `instance`, `code`를 포함합니다. `type`은 기본값 `about:blank`일 때 생략됩니다. 요청 ID 기능을 켜면 `requestId`도 포함합니다. 예제 JAR에서 확인한 응답입니다.

```json
{"detail":"No static resource missing.","instance":"/missing","status":404,"title":"Not Found","code":"NOT_FOUND","requestId":"verify-42"}
```

| 상황 | HTTP 상태와 `code` | 내용 |
| --- | --- | --- |
| 서비스가 `ApiException(404, "NOTE_NOT_FOUND", "메모를 찾을 수 없습니다.")`을 던집니다. | 지정한 상태와 코드 | 메시지가 `detail`이 되므로 사용자에게 보여도 되는 문구만 넣습니다. 코드는 `NOTE_NOT_FOUND`처럼 대문자 스네이크 표기입니다. |
| `@Valid` 요청 본문이나 `@Min` 같은 메서드 파라미터 검증에 실패합니다. | 400 · `VALIDATION_FAILED` | `errors`에 `field`, 제약 이름 `code`(`NotBlank` 등), `message`를 담습니다. |
| 없는 경로, 허용하지 않는 메서드 등 Spring MVC 표준 오류입니다. | Spring의 상태 · `NOT_FOUND`, `METHOD_NOT_ALLOWED` 등 HTTP 상태 이름 | Boot의 `spring.mvc.problemdetails` 처리기 대신 이 처리기가 등록됩니다. |
| 처리하지 않은 예외입니다. | 500 · `INTERNAL_ERROR` | 예외 메시지와 스택은 응답에 넣지 않고, 요청 메서드·경로·`requestId`와 함께 `ERROR` 로그로 남깁니다. |

Spring Security 예외와 `@ResponseStatus`가 붙은 예외는 기존 처리 경로를 따릅니다. 서비스가 `ResponseEntityExceptionHandler` 빈을 직접 등록하면 이 처리기는 등록되지 않습니다. 요청 ID는 영문자·숫자로 시작하고 `.`, `_`, `:`, `-`를 포함한 128자 이하일 때만 그대로 사용하며, 그렇지 않으면 UUID를 새로 만듭니다. 외부에서 직접 호출할 수 있는 서비스는 `trust-incoming=false`로 항상 새 값을 만들 수 있습니다.

## Actuator를 선택하는 방법

Spring MVC 서비스에서 사용하는 Boot BOM과 웹 starter를 유지하고 다음 의존성을 추가합니다. 공통 BOM만 가져온 서비스에는 Actuator가 추가되지 않습니다.

```groovy
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.9.0')
    runtimeOnly 'run.iknow.back:iknow-back-actuator'
}
```

모듈은 Spring Boot의 자동 구성을 사용합니다. 예제처럼 서비스에 관리 설정이 없으면 같은 포트에서 `GET /actuator/health`로 전체 상태를 조회할 수 있습니다. 정상 상태는 `UP`이며, 기본 응답에는 각 구성 요소의 상태나 디스크 경로 등 상세 정보가 포함되지 않습니다. `/actuator`는 health 관련 링크를 제공합니다. `/actuator/env`와 `/actuator/configprops`는 HTTP 404를 반환합니다. 서비스가 제공하는 `GET /health`는 두 구성에서 모두 HTTP 200과 `{"status":"ok"}`를 반환합니다.

소비 예제의 `GET /ready`는 Actuator 선택 여부와 관계없이 제공합니다. [저장 구성별 준비 상태](spring-modules.md#spring-boot-서비스의-모듈-구조)는 예제의 DataSource 연결을 기준으로 판단합니다.

운영 서비스는 다음 Boot 속성으로 HTTP 공개 범위와 응답 내용을 지정할 수 있습니다. 모듈은 서비스의 환경 변수와 프로필 설정을 그대로 따르므로 배포할 때 실제 값을 확인합니다.

```properties
management.endpoints.web.exposure.include=health
management.endpoint.health.show-details=never
management.endpoint.health.show-components=never
```

`management.endpoints.web.base-path=/manage`를 설정하면 관리 상태 경로가 `/manage/health`로 이동합니다. 서비스별 상태 점검을 추가할 때는 Boot의 상태 점검 API를 소비 서비스의 컴파일 클래스패스에 추가하고 `HealthIndicator` 빈을 등록합니다. HTTP 공개 설정과 인증은 별도로 적용되므로 다른 관리 기능을 열 때는 서비스에서 해당 경로에 접근할 수 있는 주체를 지정합니다.

## 후보 버전 검증

BOM과 모듈 후보를 로컬 저장소에 발행합니다. 1.9.0은 별도 빌드 두 곳과 Maven Central에서 받은 파일의 체크섬을 비교했습니다. 버전별로 다음 SHA-256 기준을 사용합니다. [Maven Central 배포 절차](central.md)를 참고합니다.

| 버전 | 체크섬 기준 | 검증 대상 |
| --- | --- | --- |
| `1.0.0` | [SHA256SUMS](../spring/SHA256SUMS) | 기존 BOM과 라이브러리 두 개에서 생성한 발행 파일 10개를 검증합니다. |
| `1.1.0` | [SHA256SUMS-1.1.0](../spring/SHA256SUMS-1.1.0) | Actuator를 포함한 BOM과 라이브러리 세 개에서 생성한 후보 파일 14개를 검증합니다. |
| `1.2.0` | [SHA256SUMS-1.2.0](../spring/SHA256SUMS-1.2.0) | 공개 파일 28개를 검증합니다. |
| `1.3.0` | [SHA256SUMS-1.3.0](../spring/SHA256SUMS-1.3.0) | 페이징 모듈을 포함한 공개 파일 33개를 검증합니다. |
| `1.4.0` | [SHA256SUMS-1.4.0](../spring/SHA256SUMS-1.4.0) | 감사 모듈을 포함한 공개 파일 38개를 검증합니다. |
| `1.5.0` | [SHA256SUMS-1.5.0](../spring/SHA256SUMS-1.5.0) | 논리 삭제 모듈을 포함한 공개 파일 43개를 검증합니다. |
| `1.9.0` | [SHA256SUMS-1.9.0](../spring/SHA256SUMS-1.9.0) | WebFlux 모듈을 포함한 공개 파일 63개를 검증합니다. |

```sh
JAVA_HOME="$(/usr/libexec/java_home -v 17)" \
  ./spring/gradlew -p spring --no-daemon --no-build-cache clean publishAllPublicationsToCandidateRepository
./spring/checksums.sh > spring/build/candidate-1.1.0.sha256
diff -u spring/SHA256SUMS-1.1.0 spring/build/candidate-1.1.0.sha256
```

저장소 루트에서 Spring 후보를 빌드하고 Boot 4.1.1과 4.0.6의 독립 소비 예제를 검사합니다.

```sh
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository
./spring/verify-consumer.sh
./spring/verify-consumer.sh "file://$PWD/spring/build/repository" 4.0.6
```

검증 스크립트는 예제를 임시 디렉터리에 복사하고 빈 Gradle 사용자 홈에서 시작합니다. 먼저 [WebFlux 예제](webflux.md)의 실행 JAR과 HTTP 계약을 확인합니다. 기본 구성과 JDBC, MyBatis, JPA·Querydsl 구성에서 각각 Actuator를 끄고 켜며 여덟 번 실행 JAR을 빌드합니다. 이어서 업무 기능을 하나씩 뺀 다섯 조합과 모두 뺀 한 조합을 검사합니다. [기능별 빌드 옵션](spring-modules.md)을 참고합니다. 각 조합에서 임시 포트로 HTTP 요청을 보내 서비스 응답과 관리 경로의 공개 범위를 확인합니다. 독립 예제는 `run.iknow.back` 그룹을 지정한 후보 저장소에서만 내려받습니다.

1.1.0 후보는 JDK 21과 Boot 4.1.1, JDK 17과 Boot 4.0.6 조합에서 독립 소비 검사를 통과했습니다. 두 조합 모두 기본 구성에서는 런타임 의존성에 Actuator가 없었고, 선택 구성에서는 starter가 전달됐습니다. 기존 `/health` 계약, 관리 상태의 상세 정보 비공개, `env`와 `configprops`의 HTTP 404, 관리 경로 재정의도 확인했습니다.

<details>
<summary>기존 사내 Nexus 1.1.0 배포 절차를 확인합니다.</summary>

## 사내 Nexus에서 사용하기

새 소비 서비스는 Nexus에 배포된 `run.iknow.back:iknow-back-bom:1.1.0`을 사용합니다. 1.1.0은 읽기 저장소에서 받은 파일 14개의 SHA-256이 [발행 체크섬](../spring/SHA256SUMS-1.1.0)과 일치함을 확인했습니다. 운영 문서에서 SSH_USER와 SSH_HOST 값을 받아 터널을 엽니다. 터널을 열어 둔 상태에서 다른 터미널이나 IDE로 Gradle을 실행합니다.

```sh
ssh -N -L 127.0.0.1:18081:127.0.0.1:8081 "$SSH_USER@$SSH_HOST"
```

현재 예제는 로컬 1.10.0 후보를 사용합니다. 1.9.0 소스에서 Maven Central의 공개 버전을 사용하려면 `-PiknowRepository=https://repo.maven.apache.org/maven2`를 지정합니다. 1.1.0 소비 예제의 `iknowRepository` 속성에는 `http://127.0.0.1:18081/repository/maven-public/`을 지정합니다. 읽기 계정은 Gradle 사용자 속성 `iknowUsername`과 `iknowPassword`로 전달합니다. 인증이 필요한 환경에서는 아래 두 환경 변수로도 지정할 수 있습니다. 네트워크에서 직접 연결하는 저장소에는 HTTPS를 사용합니다.

```sh
export ORG_GRADLE_PROJECT_iknowUsername=pkg-reader
# ORG_GRADLE_PROJECT_iknowPassword는 자격 증명 관리 도구에서 주입합니다.
./spring/verify-consumer.sh http://127.0.0.1:18081/repository/maven-public/ 4.1.1
```

### Nexus에서 1.1.0 발행 파일을 검증하기

발행 전에 Nexus 읽기 저장소에 같은 1.1.0 좌표가 있는지 확인합니다. 이미 발행된 파일이 후보와 다르면 새 버전을 정합니다. 발행 후에는 읽기 저장소에서 14개 파일을 모두 내려받아 후보 체크섬과 대조합니다.

아래 예시는 HTTPS 읽기 저장소를 `NEXUS_READ_URL`로 지정하고, 그 호스트의 읽기 자격 증명을 담은 netrc 파일의 절대 경로를 `NEXUS_NETRC`로 지정한 경우입니다. 저장소 루트에서 실행합니다.

```sh
(
  set -eu
  manifest="$PWD/spring/SHA256SUMS-1.1.0"
  scratch="$(mktemp -d)"
  trap 'rm -rf "$scratch"' EXIT
  cd "$scratch"
  while read -r checksum artifact; do
    mkdir -p "$(dirname "$artifact")"
    curl --fail --silent --show-error --netrc-file "$NEXUS_NETRC" \
      --output "$artifact" "${NEXUS_READ_URL%/}/$artifact"
  done < "$manifest"
  shasum -a 256 -c "$manifest"
)
```

</details>

## 호환성

공통 라이브러리는 Gradle 9.9.4과 JDK 17을 사용합니다. 시계와 응답 헤더 모듈은 Boot 4.0.6 API를 컴파일할 때만 참조합니다. Actuator 모듈은 4.0.6 starter를 런타임 의존성으로 선언하며, 독립 예제에서는 서비스가 가져온 Boot BOM 버전에 맞춰 starter가 해석됩니다.

## 1.2.0부터 지원하는 HTTP 보호 설정

iknow.security-headers.enabled=true로 활성화합니다. 각 항목은 iknow.security-headers 아래에서 false로 끕니다. 소비 서비스가 iknowSecurityHeaders 빈을 정의하면 기존처럼 전체를 대체합니다.

| 항목 | Spring JSON API | Next 예제 |
| --- | --- | --- |
| nosniff | nosniff | nosniff |
| frame | DENY | CSP frame-ancestors 'none' |
| referrer | no-referrer | strict-origin-when-cross-origin |
| csp | default-src 'none' 및 frame-ancestors 'none' | 요청마다 nonce 사용 |
| hsts | HTTPS에서만 1년 | 배포 게이트웨이 설정 |
| JSON 본문 | 65536바이트 | 워크플로 4096바이트 |

예제는 iknow.json-limit.enabled=true로 동기 MVC 필터를 켭니다. iknow.json-limit.bytes로 상한을 설정합니다. JSON 및 +json은 고정 길이와 chunked 모두 초과 시 413 PAYLOAD_TOO_LARGE와 no-store를 반환합니다. 다른 미디어 유형은 게이트웨이에서 별도로 제한합니다. 브라우저 요청에는 두 상한 중 작은 값이 적용됩니다.

## 프로브와 종료

| 용도 | 경로 | 초기 지연 / 주기 / 연속 실패 | 조치 |
| --- | --- | --- | --- |
| startup | /health | 0초 / 2초 / 30회 | 시작 중 다른 검사 유예 |
| liveness | /health | 5초 / 10초 / 3회 | DB와 무관한 프로세스 장애 시 재시작 |
| readiness | /ready | 0초 / 1초 / 1회 | DB 연결 실패 또는 REFUSING_TRAFFIC이면 503, 트래픽 제외 |

observe 프로필의 관리 포트 127.0.0.1:9091은 로컬 전용이다. /actuator/health는 DB 장애도 DOWN이 될 수 있어 재시작 판단에 사용하지 않는다. SIGTERM 시 먼저 준비 상태를 내리고 example.shutdown.drain-ms(기본 1000ms, 최대 10000ms) 동안 마지막 검사를 받는다. 로드밸런서 반영 시간에 맞게 조정한다. 이후 새 연결을 닫고 진행 중 요청은 단계당 20초, 예약 작업은 10초까지 기다린다. 종료 유예 시간은 이 합과 여유 시간을 포함해 45초 이상으로 시작한다.

Docker가 있는 개발 환경에서 ./spring/gradlew -p spring check는 Testcontainers PostgreSQL 18로 기존 DB를 이관하고 SQL 초기화를 끈 채 /ready와 로그인·메모·보고서를 검증한다. Docker가 없으면 생략 사유를 표시한다. CI는 서비스 DB에서 구·신 앱을 각각 검증하고 Linux에서 실제 SIGTERM을 보낸다. JVM의 정상적인 SIGTERM 종료 상태 143과 0을 허용하며 요청 완료와 작업 원자성도 확인한다.
