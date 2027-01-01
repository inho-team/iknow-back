# Spring Boot 서비스의 모듈 구조

QAID 연동 프로젝트의 `settings.gradle`과 각 모듈의 의존성 선언을 기준으로 삼았습니다. 새 서비스에서는 `spring/example`을 Gradle 루트로 사용합니다. 팀 공통 라이브러리는 이 서비스 바깥에서 Maven 좌표로 가져옵니다.

| 디렉터리 | 책임과 의존 방향 |
| --- | --- |
| `core/application` | Spring Boot를 시작하고 HTTP 요청과 설정을 처리합니다. 도메인을 호출하고 사용할 어댑터를 조립합니다. 실행 가능한 JAR은 이 모듈에서 만듭니다. |
| `core/domain` | 업무 모델과 서비스가 필요로 하는 포트 인터페이스를 둡니다. JDK 타입을 사용하며 메모 기능을 켜면 `NoteStore`가 [페이징](pagination.md), [검색](search.md), [감사 정보](audit.md), [논리 삭제](soft-delete.md), [낙관적 잠금](optimistic-lock.md) 타입도 사용합니다. |
| `client/<연동 대상>` | 외부 시스템을 호출할 때 모듈을 추가합니다. 연동용 포트는 도메인이 정의하고 어댑터가 구현합니다. |
| `storage/<저장 방식>` | `storage/jdbc`에는 Spring의 `JdbcTemplate`으로 작성한 SQL을 두고, `storage/mybatis`에는 SQL 매퍼를 두고, `storage/jpa`에는 엔티티와 Querydsl 쿼리를 둡니다. 세 모듈은 각각 `core/domain`의 저장 포트를 구현합니다. |
| `spring/support` (라이브러리 저장소) | 여러 서비스가 공유하는 시계, 보안 헤더, MVC와 WebFlux 웹 표준 등의 소스를 둡니다. 소비 서비스는 필요한 라이브러리만 선택합니다. |

## JDBC만 사용하는 방법

`-Pstorage=jdbc`를 지정하면 `storage/jdbc`의 `JdbcNoteStore`가 `NoteStore`를 구현합니다. 이 구성에는 MyBatis, Hibernate, Querydsl이 포함되지 않습니다. `-PwithNotes=false`를 함께 지정하면 메모 예제 구현도 제외됩니다.

`features/jdbc`는 계정, 조직, 메모, 보고서가 함께 쓰는 업무용 코드입니다. 저장 방식 선택은 `NoteStore` 예제에 적용되며, 업무 기능은 세 구성 모두에서 Spring JDBC를 사용합니다.

## 업무 기능을 선택하는 방법

저장소를 선택하면 `core/application`은 업무용 JDBC 어댑터를 런타임에만 추가합니다. Spring이 어댑터를 각 기능의 저장소 인터페이스에 주입합니다. 아래 표의 모듈은 독립 예제 안에서 빌드하며 공통 BOM에 배포하지 않습니다.

JDBC, MyBatis, JPA에서는 네 기능이 기본으로 포함됩니다. 아래 옵션을 조합해 필요한 기능만 남깁니다. 값은 `true` 또는 `false`입니다. `-Pstorage=none`에서는 업무 기능을 넣지 않습니다. 기능을 빌드에 포함한 경우에도 HTTP 경로를 열려면 `example.workflows.enabled=true`를 지정합니다.

| 빌드 옵션 | 실행 JAR에서 빠지는 모듈 | 남은 기능을 사용할 때 |
| --- | --- | --- |
| `-PwithAccounts=false` | `account`, `account-jdbc` | 가입·로그인·로그아웃이 사라집니다. 인증이 필요한 요청에는 신뢰하는 외부 시스템이 등록한 토큰을 사용합니다. 조직을 사용하면 구성원 명부도 공급해야 합니다. |
| `-PwithOrganizations=false` | `organization`, `organization-jdbc` | 개인 소유 데이터만 허용합니다. 인증된 메모·보고서 요청에 `X-Organization-Id`가 있으면 403을 반환합니다. |
| `-PwithNotes=false` | `note`, `note-jdbc`, 저장 방식별 `NoteStore` 예제 클래스 | 메모 생성·조회·수정 API가 사라집니다. 보고서는 같은 소유자의 기존 메모를 사용할 수 있습니다. 원본이 없거나 다른 소유자라면 404를 반환합니다. |
| `-PwithReports=false` | `report`, `report-jdbc` | 보고서 API·작업 실행기·만료 보고서 삭제가 중단됩니다. 기존 작업이 남아 있다면 처리할 인스턴스를 유지합니다. |

예를 들어 계정과 메모만 사용하는 서비스는 후보 발행 후 아래처럼 빌드합니다.

```sh
./spring/gradlew -p spring/example "-PiknowRepository=file://$PWD/spring/build/repository" \
  -Pstorage=mybatis -PwithOrganizations=false -PwithReports=false \
  :core:application:bootJar :core:application:test
```

각 업무 모듈은 `shared`의 공통 인터페이스만 사용합니다. 각 `*-jdbc` 모듈은 해당 업무 모듈과 공통 `jdbc`·`shared`에만 의존합니다. `shared`에는 토큰 조회와 조직 접근 권한 인터페이스, 요청 제한 정책이 있습니다. `jdbc`는 토큰 검증용 조회, 공통 항목 저장, 요청량 집계와 만료 데이터 정리를 담당합니다. 네 기능을 모두 끄면 두 공통 업무 모듈도 빠집니다.

새 서비스에 필요한 소스만 복사하려면 `spring/example/gradle.properties`에 제외할 기능을 `withAccounts=false`처럼 기록합니다. 이때는 `-P`를 붙이지 않습니다. [settings.gradle](../spring/example/settings.gradle)이 꺼진 기능을 Gradle 프로젝트에서 제외하므로 `features/account`와 `features/account-jdbc`를 복사하지 않아도 됩니다. 다른 기능도 같은 규칙을 따릅니다. 메모를 끄면 `core/domain`과 세 저장 어댑터의 `src/notes`, `core/application/src/notesTest`도 생략할 수 있습니다. 다시 켜려면 생략한 소스도 복원합니다.

기능 선택은 기존 테이블과 데이터를 삭제하지 않습니다. DB 스키마와 마이그레이션은 모든 조합에서 동일합니다. [외부 토큰 및 업무 API 설정](workflows.md)

### 의존성 검사

Pitter의 폴더별 허용 목록과 순환 검사 방식을 [Gradle 프로젝트 의존성 검사](../spring/example/module-boundaries.gradle)에 적용했습니다. 예제에서 `test`, `check`, `bootJar`를 실행하면 `checkModuleBoundaries`가 먼저 실행됩니다. 신규 Java 모듈과 허용할 직접 참조를 표에 등록합니다. 예를 들어 보고서와 메모 모듈 사이에 어느 방향으로든 직접 참조를 추가하면 빌드가 실패합니다. JDBC 구현은 어댑터에 두고 기능은 자신이 정의한 저장소 인터페이스를 사용합니다.

### ArchUnit 클래스 검사

`core/application`의 `LayerBoundaryTest`는 테스트 클래스를 제외한 실제 클래스 경로를 읽습니다. 도메인은 JDK, 도메인, 페이징, 검색, 감사 정보, 논리 삭제 및 낙관적 잠금 타입에만 의존하며 저장 어댑터는 자기 패키지와 지정된 포트만 참조합니다. 컨트롤러와 예외 처리기는 JDBC·DataSource·트랜잭션·저장 구현에 접근하지 않습니다. `WorkflowLimits`, `Quota`, `JdbcQuota`에는 함수형 콜백을 전달하지 않습니다. 사용하지 않는 기능의 클래스는 해당 조합에 없으므로 전체 구성에서도 반드시 실행합니다.

## QAID에서 가져온 경계

원본은 실행·도메인 2개, 외부 클라이언트 2개, 저장 어댑터 2개, 로깅·모니터링·유틸리티 3개로 구성됩니다. 원본의 도메인은 공통 유틸리티를 참조하고, 외부 클라이언트와 저장 어댑터는 도메인을 참조합니다. 실행 모듈에서는 구현 타입을 직접 참조하는 의존성과 실행 시 조립하는 의존성을 구분합니다.

소비 예제의 `GET /health`는 프로세스가 HTTP 요청에 응답하는지 확인합니다. 저장 구성을 선택하면 실행 모듈이 해당 어댑터를 `runtimeOnly` 의존성으로 추가하고 메모 기능이 켜져 있으면 Spring이 `NoteStore` 빈 하나를 등록합니다. `GET /ready`는 DataSource가 있을 때 커넥션을 얻고 JDBC `Connection.isValid(1)`로 확인합니다. 커넥션이 유효하지 않거나 JDBC 오류가 발생하면 HTTP 503을 반환하고, 연결을 다시 사용할 수 있게 되면 HTTP 200을 반환합니다.

## 저장 구성 선택

저장소 루트에서 공통 라이브러리를 로컬 Maven 저장소에 발행한 뒤 예제를 실행합니다. 아래 세 명령 중에서 원하는 `bootRun` 명령 하나를 선택합니다.

```sh
./spring/gradlew -p spring publishAllPublicationsToCandidateRepository
export ORG_GRADLE_PROJECT_iknowRepository="file://$PWD/spring/build/repository"

./spring/gradlew -p spring/example :core:application:bootRun
./spring/gradlew -p spring/example -Pstorage=jdbc :core:application:bootRun
./spring/gradlew -p spring/example -Pstorage=mybatis :core:application:bootRun
./spring/gradlew -p spring/example -Pstorage=jpa :core:application:bootRun
```

`storage`의 기본값은 `none`입니다. 네 명령 모두 `-PwithActuator=true`를 추가하면 Actuator를 함께 사용할 수 있습니다. 기본 저장 구성에서는 DB 드라이버 없이 기존 HTTP 예제를 실행합니다. 빌드할 때 `jdbc`, `mybatis` 또는 `jpa`를 선택하면 같은 구성으로 실행 JAR도 만들 수 있습니다. 위 명령에서 `:core:application:bootRun`을 `:core:application:bootJar`로 바꾸면 됩니다.

두 어댑터에서 `save`는 호출자가 지정한 새 식별자로 메모를 추가합니다. `findById`는 식별자가 없으면 빈 `Optional`을 반환합니다. `findByTopic`은 주제가 정확히 일치하는 메모를 식별자 오름차순으로 반환합니다.

## 데이터베이스와 검증 범위

세 저장 구성은 기본적으로 H2 인메모리 DB를 사용하며 프로세스가 끝나면 데이터가 사라집니다. Spring Boot가 시작할 때 저장 구성에 포함된 `schema.sql`로 테이블을 만듭니다. JPA는 엔티티와 이 스키마가 일치하는지 검사합니다. 연결 설정은 Spring Boot의 `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password`로 지정할 수 있습니다. 외부 DB를 사용하려면 해당 JDBC 드라이버와 테이블을 준비해야 합니다.

### DB와 요청 예산

| 항목 | 기준 |
| --- | --- |
| Hikari 최대 / 최소 유휴 | 10 / 1, 인스턴스 수를 곱해 DB 연결 한도에서 관리용 연결을 뺀다 |
| 유휴 / 최대 수명 / keepalive | 600초 / 1800초 / 120초 |
| 풀 대기 / 검증 | 1000ms / 500ms |
| PostgreSQL 권장 JDBC | connectTimeout=1, socketTimeout=3, tcpKeepAlive=true |
| 준비 상태 | 풀 대기 1초 + isValid(1) 1초, BFF 3초 중 약 1초를 전송·스케줄링에 남긴다 |
| 개인 GET / PATCH / 조직 GET | 6 / 6 / 6문장 |
| 로그인(기존 해시 전환 포함) / 조직 보고서 등록 / 결과 | 9 / 11 / 6문장 |
| 100건 정리 / 기동 / RSS | 6문장 / 20초 / 512MiB |

예시 URL은 jdbc:postgresql://db:5432/app?connectTimeout=1&socketTimeout=3&tcpKeepAlive=true 이다. 장애 때의 실제 드라이버 지연을 별도 확인한다. 연결 누수 진단은 테스트 프로필에서만 leak-detection-threshold=2000으로 켠다. SQL 수는 WorkflowTest가 만드는 한도 행 상태와 순서 기준이다. 요청 처리 중의 JDBC execute 계열 호출과 직접 실행한 정리 배치를 세며 동시 워커는 제외한다. 새 한도 행과 충돌 재시도에 따라 다른 요청의 비용은 달라질 수 있다. DB 잠금을 얻은 다음 별도 statement_timestamp()를 읽어 대기 시간과 여러 앱 서버의 시계 차이를 배제한다.

검증 환경은 OpenJDK 17, Gradle 9.9.4, Spring Boot 4.1.1, H2 2.4.240입니다. JDBC와 MyBatis는 H2 기본 SQL 방언으로 쿼리를 실행하고, JPA는 Hibernate의 `H2Dialect`를 사용합니다. CI는 Spring Boot 4.0.6에서도 같은 네 구성을 검사합니다. 이 버전의 JPA 구성은 Hibernate ORM 7.2.12.Final을 사용합니다. 검증한 DB 방언은 H2입니다.

| 구성 | 검증한 의존성과 설정 |
| --- | --- |
| JDBC | Spring Boot BOM으로 `spring-boot-starter-jdbc` 버전을 관리합니다. `JdbcTemplate`은 호출자의 트랜잭션에 참여합니다. |
| MyBatis | Boot 4.0.6은 MyBatis Spring Boot Starter 4.0.1과 MyBatis-Spring 4.0.0을, Boot 4.1.1은 둘 다 4.1.0을 사용합니다. MyBatis는 공통으로 3.5.19입니다. 테스트에서 모든 Boot 런타임 모듈의 실제 버전이 선택한 버전과 같은지 확인합니다. [MyBatis의 Boot·Java 호환표](https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/index.html) |
| JPA·Querydsl | Jakarta Persistence 3.2.0, Hibernate ORM 7.4.5.Final, Querydsl 5.1.0을 사용합니다. `querydsl-jpa`와 `querydsl-apt`에 각각 `jakarta` 분류자를 지정합니다. [Spring Data JPA의 Querydsl 설정](https://docs.spring.io/spring-data/jpa/reference/repositories/core-extensions.html#core.extensions.querydsl) |

후보 빌드와 `./spring/verify-consumer.sh`를 실행하면 공통 라이브러리를 로컬 Maven 저장소에 발행한 뒤 임시 디렉터리와 빈 Gradle 사용자 홈에서 [WebFlux 예제](webflux.md)를 검사하고, 각 저장 구성에 Actuator를 끄고 켜며 여덟 조합을 차례로 빌드합니다. 이어서 각 기능을 하나씩 제외한 다섯 조합과 전체 제외 조합을 검사합니다. 제외한 경로의 HTTP 404, 남은 기능의 동작, 외부 토큰과 소유자별 접근 권한을 확인합니다. 각 구성에서 실행 JAR, 런타임 의존성 및 기존 HTTP 계약을 확인합니다. 세 저장 구성에는 같은 테스트를 적용해 격리된 H2 DB에서 저장 후 조회, 없는 식별자 조회, 조건 검색과 정렬, 트랜잭션 롤백을 검증합니다. JPA 모듈은 JDK 17 컴파일러로 엔티티에서 Querydsl Q 타입을 생성합니다. JDK 21에서 예제를 실행할 때도 빌드 환경에 JDK 17이 필요합니다. [검증 및 Nexus 사용 방법](spring.md)
