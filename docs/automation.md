# 표준을 개발하고 발행하는 절차

## 후보 버전과 빌드

JDK 17로 [개발 기준](development.md)의 두 명령을 실행합니다. 소비 예제는 `spring/example/gradle.properties`의 iknowStandardVersion으로 BOM과 run.iknow.back.java-conventions 플러그인을 함께 선택합니다. 플러그인이 각 Java 모듈에 -Xlint:all과 -Werror를 설정합니다. 두 모듈의 버전이 어긋나지 않도록 생산자 버전도 `./spring/test-candidate.sh`로 대조합니다. 이미 배포한 버전의 내용은 바꾸지 않습니다.

다음 버전을 만들 때만 `python3 tools/version.py 1.10.0`처럼 현재보다 높은 정식 버전을 지정합니다. 같은 PR에 [안내 템플릿](upgrading/0000-template.md)을 복사해 docs/upgrading/버전.md를 작성한다. 두 설정을 함께 커밋하고 새 체크아웃에서 후보를 다시 만듭니다. 이전 버전의 파일을 제외하려면 `./spring/checksums.sh`를 사용합니다.

## CI와 릴리스

- 두 main은 최신 기본 브랜치와 통합한 PR에서 필수 검사를 통과해야 합니다. 백엔드의 두 Boot 검사와 프런트엔드의 일반 검사 및 실서버 연동 검사를 각각 필수로 지정합니다. 관리자를 포함하며 최소 승인 인원은 0명입니다.
- 운영 데이터에 연결하지 않습니다. CI는 테스트 전용 PostgreSQL에 무작위 스키마를 생성하고 이관 충돌, 재실행, 백업 복원, 보존 표시와 삭제 예외를 확인합니다. 로컬에서도 PostgreSQL 서버와 동일한 주 버전의 pg_dump와 pg_restore를 준비합니다.
- 인접한 프런트엔드 저장소를 준비하고 `PUBLISH=false ./tools/release.sh 1.10.0 ../iknow-front`를 실행합니다. JDK 17, Node 24, pnpm 10.32.1, Chromium과 Python 3이 필요합니다. spring/build/release 아래에 변경 이력, 라이브러리와 JAR 체크섬, 다음 연동 검사 설정이 생깁니다.
- 실제 발행은 두 저장소 변경을 main에 반영한 뒤 백엔드 main의 Publish verified Spring standard에서 버전을 입력합니다. nexus-release 환경은 main으로 한정하고 승인 절차를 설정합니다. Nexus에 접근할 수 있는 실행기 라벨은 NEXUS_RUNNER에 지정합니다. 서로 다른 HTTPS 저장소의 쓰기 주소를 NEXUS_CANDIDATE_URL과 NEXUS_RELEASE_URL에 지정합니다. 후보 저장소에서는 같은 계정으로 읽기도 가능해야 합니다. NEXUS_USERNAME, NEXUS_PASSWORD, FRONT_TOKEN은 환경 비밀로 관리합니다. FRONT_TOKEN에는 프런트엔드의 콘텐츠, 워크플로 파일 변경 및 PR 작성 권한이 필요합니다.
- Nexus 후보 저장소에 먼저 게시하고 해당 저장소를 사용해 소비 예제를 빌드합니다. 실서버 연동 검사가 끝나면 정식 저장소에 게시하고 GitHub 릴리스를 만듭니다. 프런트엔드의 공개 사전 릴리스와 체크섬 갱신 PR을 생성합니다. 소비 프로젝트에서 PR 검사를 확인한 후 병합합니다. 부분 실패 시 Nexus와 두 릴리스의 존재 여부와 체크섬을 확인합니다. 게시된 버전을 덮어쓰지 않고 누락된 단계만 복구합니다. 장애 시 이전에 검증한 태그와 체크섬을 한 쌍으로 복구합니다.
- Renovate는 dependency-updates 환경의 RENOVATE_TOKEN과 비공개 Maven 읽기 전용 RENOVATE_HOST_RULES를 설정하고 저장소 변수 RENOVATE_ENABLED를 true로 지정하면 매주 월요일 01시 23분 UTC에 실행합니다. 독립 소비 프로젝트에는 예제의 renovate.json을 루트에 두고 사설 저장소 주소를 해당 환경에 맞춥니다. 표준 자체의 버전 변경은 생산자와 예제를 함께 변경합니다.

## 관측과 장애 대응

Actuator를 포함해 빌드하고 신뢰하는 BFF 뒤에서만 observe 프로필을 켭니다. JSON 로그의 trace.id와 parent.id를 BFF의 trace와 대조합니다. 외부에서 받은 식별자는 인증 용도로 사용하지 않습니다. 별도 관리 포트는 기본적으로 127.0.0.1:9091입니다. 같은 호스트에서 Prometheus가 job 이름 iknow로 /actuator/prometheus를 수집하게 구성합니다.

[경보 규칙](../ops/alerts.yml)은 수집 중단 2분, 5xx 비율 5% 초과 5분, p95 1초 초과 10분을 초기 기준으로 사용합니다. 실제 알림 수신자는 운영 환경의 Alertmanager에서 지정합니다. 장애 시 /health와 /ready를 비교하고 DB 연결 대기, 요청 ID, BFF의 재시도 횟수를 확인합니다. 삭제 이상이 있으면 [보존 및 복원 절차](workflows.md)를 따릅니다.

## 예제 성능 회귀 검사

CI의 Measure cold start and RSS는 MyBatis·H2·네 기능·관리 포트 비활성 구성의 실제 bootJar를 두 CPU와 최대 힙 384MiB로 세 번 실행한다. 최초 /ready 200까지의 시간과 직후 RSS 중앙값이 각각 20초, 512MiB를 넘으면 실패한다. 개발 PC의 Linux 컨테이너에서 다른 빌드와 병행한 세 번의 중앙값은 Boot 4.0.6에서 10479ms와 186320KiB, 4.1.1에서 13682ms와 186244KiB였다. CPU 경합과 JVM 메모리 변동을 고려해 여유를 둔 회귀 기준이다. 실제 운영 SLA는 서비스별로 측정한다.

독립 소비 검사에서 WorkflowTest가 [요청별 SQL 상한](spring-modules.md#db와-요청-예산)을 확인한다. H2와 PostgreSQL 18의 개인 조회·수정, 조직 조회, 로그인, 보고서 등록·결과, 100건 정리 실측은 각각 6·6·6·9·11·6·6문장이다. 잠금 대기 이후 DB 시각 보정 검사를 함께 유지한다. 현재 예제에는 외부 HTTP 호출이 없으므로 아웃바운드 기본 모듈은 도입하지 않는다. 실제 호출 서비스가 멱등성과 재시도 예산을 정해 [운영 기준](operations.md)을 적용한다.

경보는 [첫 5분 장애 대응 절차](runbook.md)를 따른다. 릴리스 전 Linux에서 tools/shutdown.sh로 종료를 리허설한다. Windows의 독립 소비 검사는 SIGTERM 생략을 출력한다.

Testcontainers는 로컬 이관 테스트 전용이다. CI의 smokeInventory가 해당 의존성 트리를 별도 SBOM으로 검사한다. JNA 5.18.1은 배포 POM이 허용한 두 라이선스 중 Apache-2.0을 선택한다. 운영 의존성 허용 목록은 변경하지 않는다.

Renovate 설정의 example.invalid 주소는 예시입니다. 사용할 저장소에 맞게 교체한 뒤 활성화합니다. 공개 릴리스에는 공개 권한을 확인한 파일만 첨부합니다.
