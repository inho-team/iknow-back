# 개발 및 오류 수정 기준

코드에서 동작을 읽을 수 있도록 이름과 타입을 정합니다. 주석에는 호환성 제약, 예외 처리의 이유처럼 코드를 읽어도 알기 어려운 근거만 남깁니다. 설계 결정, 설정 방법과 복구 절차는 `docs/`에 적고 README에서 연결합니다.

## 변경을 검증하는 방법

1. 오류를 재현한 명령, 입력 조건과 실패한 검사를 확인합니다. 입력에 비밀 값이 있으면 기록에서 제외합니다.
2. Gradle 출력에서 첫 번째 오류의 파일, 위치와 규칙을 확인합니다. 공개 응답을 바꿔야 할 때는 소비 코드와 기존 계약을 먼저 확인합니다.
3. 원인을 수정한 뒤 같은 입력으로 실패가 사라졌는지 확인하고, 저장소 루트에서 아래의 후보 빌드와 독립 소비 검사를 실행합니다. 새 실패 경로에는 회귀 테스트를 추가합니다.

```sh
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository
./spring/verify-consumer.sh
```

개발자가 보는 오류에는 실패한 작업, 실제로 확인한 상태, 기대한 값이나 범위, 다음 확인 지점을 적습니다. 오류 코드가 있으면 검사와 문서에서 같은 코드를 사용합니다. 원인을 모르면 관찰한 사실만 적습니다. 토큰, 비밀번호, 쿼리 문자열과 응답 원문은 오류에 넣지 않습니다.

## 검사 결과를 읽는 예

`LayerBoundaryTest`가 실패하면 첫 번째 위반에 표시된 호출 클래스와 대상 타입을 확인합니다. 웹 계층의 저장 접근은 서비스나 포트 뒤로 옮기고 `BrokenController` 검출 테스트가 계속 통과하는지 확인합니다.

Spring 모듈과 소비 예제는 `javac -Xlint:all -Werror`로 컴파일합니다. 공통 모듈은 `-parameters`로 컴파일해 검증 오류의 파라미터 이름을 응답에 담습니다. 자동 구성을 추가하거나 바꾸면 해당 모듈의 `src/test`에서 내장 서버로 켬·끔과 HTTP 계약을 검사하고, 소비 예제에서 Boot 4.0.6과 4.1.1을 다시 확인합니다. 예를 들어 `[rawtypes]`가 나오면 메시지에 표시된 파일과 줄에서 제네릭 타입 인자를 확인합니다. 독립 소비 검사는 로컬 Maven 후보를 이용해 실행 JAR을 만들고 HTTP 계약을 확인합니다. 모듈 빌드에는 JDK 17이 필요합니다.

## 후보 발행 체크리스트

- [ ] [결정 기록](adr/README.md)과 [버전 규칙](versioning.md)을 검토합니다. 대체된 기록은 보존하고 superseded by NNNN을 표시합니다.
- [ ] 후보 빌드와 두 Boot 버전의 소비 검사를 통과하고 POM의 라이선스, 저장소 URL과 SCM을 확인합니다.
- [ ] PR의 runtime-audit 아티팩트에서 bom.json, licenses.tsv, vulnerabilities.json을 확인합니다. JDBC, MyBatis, JPA에서 Actuator를 켠 예제 런타임의 합집합을 검사합니다. Gradle 캐시에 없는 공개 POM은 Maven Central에서 조회합니다. 미확인 라이선스나 tools/runtime-licenses.txt에 없는 조합, 수정 버전이 있는 HIGH·CRITICAL 취약점 또는 스캐너 실행 오류는 실패입니다. 자사 모듈은 후보 POM을 대조해 Apache-2.0으로 기록합니다. 제3자 의존성의 재배포 조건은 별도로 검토합니다.
- [ ] 발행 PR에 `spring/SHA256SUMS-버전`, CHANGELOG.md, docs/spring.md의 모듈 버전 표를 함께 반영합니다. 발행 전에는 후보로 명시합니다.

## 소비 예제의 HTTP 처리

컨트롤러와 예외 처리기는 `ResponseEntity`로 상태와 헤더를 명시합니다. `LayerBoundaryTest`에서 반환 타입과 저장소 접근 경계를 검사합니다. `HealthController`는 `HealthService`를 통해 준비 상태를 확인합니다. 트래픽을 받는 상태에서만 `ReadinessProbe`의 구현체가 DB 연결을 확인합니다. 생존 확인은 저장소와 독립적으로 동작합니다.

메모 API는 `NoteService`와 `NoteRepository`를 사용합니다. 메모 생성의 멱등성 처리와 조건부 갱신은 JDBC 어댑터의 트랜잭션 경계 안에 유지합니다. [업무 오류의 표시 언어](workflows.md#업무-오류의-표시-언어)는 예제에서 처리합니다.

## Java 포맷과 정적 검사

JDK 17에서 `./spring/gradlew -p spring spotlessApply`로 공통 모듈의 Java 파일을 정리합니다. 로컬 후보를 만든 뒤 예제에서 `./spring/gradlew -p spring/example "-PiknowRepository=file://$PWD/spring/build/repository" -Pstorage=mybatis spotlessApply`를 실행합니다. 같은 명령의 마지막 작업을 `check`로 바꾸면 포맷, 컴파일, Checkstyle, 테스트를 함께 검사합니다. Spotless는 `src/**/*.java`만 처리하며 SQL과 마이그레이션 해시는 변경하지 않습니다.

`spring/example/quality.gradle`에서 Palantir Java Format과 LF, Error Prone, NullAway, Checkstyle을 관리합니다. 공통 빌드는 Java 플러그인을 적용할 때 이 파일을 읽고 독립 예제는 `iknowQualityScript`를 지정해 규약 플러그인을 통해 적용합니다. 속성을 지정하지 않은 외부 소비자의 빌드에는 도구를 추가하지 않습니다. NullAway는 `@NullMarked` 범위에서 오류로 처리합니다. `checkstyleMain` 상한은 메서드 80줄, 순환 복잡도 15, 조건문 중첩 4, 인자 7개입니다. 여러 요청을 이어서 검증하는 테스트는 메서드 길이만 165줄까지 허용합니다.

독립 소비 검사는 복사한 예제에서 `spotlessCheck checkstyleMain`을 먼저 실행합니다. 데이터베이스 변경이 없어도 별도의 테스트 DB에서 `./spring/migrations/test.sh`로 기존 버전 이력과 롤백을 확인합니다.

### 구매 승인 조직 구성원

GET /api/v1/approval-members는 관리자만 호출할 수 있습니다. 인증 세션과 X-Organization-Id로 역할을 확인하며 다른 조직의 계정은 반환하지 않습니다. actor는 workflow_account.id입니다. limit은 1~100이며 기본 20입니다. nextCursor가 null이 아니면 다음 요청의 cursor에 전달합니다. 역할 관리와 동일하게 계정 ID 순서로 조회합니다. 승인 계약을 변경하면 spring/contract/approvals.json을 프런트 contracts/approvals.json과 동기화하고 타입을 다시 생성합니다.
