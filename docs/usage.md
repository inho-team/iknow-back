# iknow-back

Spring Boot용 BOM과 선택형 라이브러리를 관리합니다. 모듈 좌표, 독립 소비 예제와 발행 절차는 [Spring Boot 안내](spring.md)에 정리했습니다. 소비 예제는 `GET /health`와 `GET /ready`를 제공합니다.

새 서비스를 시작할 때 GitHub의 **Use this template**로 저장소를 생성합니다. 예제 앱에서 제품 개발을 시작하고, 공통 기능을 개선하면 저장소 관리자에게 원본 저장소의 변경을 요청합니다. 템플릿에서 만든 서비스에는 이후 변경 사항이 자동 병합되지 않습니다.

## 실행과 검증

JDK 17을 준비한 후 저장소 루트에서 실행합니다.

```sh
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository
./spring/gradlew -p spring/example "-PiknowRepository=file://$PWD/spring/build/repository" :core:application:bootJar
java -jar spring/example/core/application/build/libs/application.jar --server.address=127.0.0.1 --server.port=3100
```

위 명령으로 실행하면 Next.js 예제의 기본 백엔드 주소인 `http://127.0.0.1:3100`에서 응답합니다. 저장소가 필요한 예제에는 `-Pstorage=jdbc`, `-Pstorage=mybatis` 또는 `-Pstorage=jpa`를 지정합니다. [독립 소비 검사](development.md)

## 공통 기능 추가

재사용할 Spring 기능은 `spring/support`에서 관리합니다. 소비 예제는 `spring/example`에 있으며, BOM과 필요한 공통 모듈을 Maven 좌표로 가져옵니다. 모듈 경계와 검증 방법은 [Spring Boot 멀티모듈 구조](spring-modules.md)를 따릅니다.

저장소 관리자가 공개 API 호환성, 의존성 패치와 구조 개선을 담당합니다. 호환성이 바뀌는 PR에는 영향받는 호출부와 교체 예시를 적습니다. [보안 대응 절차](security.md)

## Next.js BFF와 백엔드의 경계

브라우저용 API와 화면에 맞춘 데이터 조합은 iknow-front의 Next.js BFF가 담당합니다. 이 서버는 도메인 계약의 소유자입니다. BFF는 기본적으로 `GET /ready`를 호출하고 결과를 화면용 응답으로 변환합니다. [프런트엔드 표준](https://github.com/inho-team/iknow-front/blob/main/docs/usage.md#nextjs-bff-표준)

| 경로 | 의미 | 응답 |
| --- | --- | --- |
| `GET /health` | 서비스 프로세스가 HTTP 요청에 응답하는지 확인합니다. | HTTP 200과 `{"status":"ok"}`를 반환합니다. |
| `GET /ready` | 서비스가 요청을 처리할 준비가 됐는지 확인합니다. Spring에서 DataSource가 있으면 현재 DB 연결을 검증합니다. | 준비 상태에서는 HTTP 200과 `{"status":"ok"}`를 반환합니다. 필요한 DB를 사용할 수 없을 때에는 HTTP 503과 `{"status":"unavailable"}`를 반환합니다. 두 응답 모두 `Cache-Control: no-store`를 보냅니다. |

기능을 추가할 때 HTTP 컨트롤러는 요청을 검증하고 애플리케이션 서비스에 위임합니다. 도메인 규칙, 리소스별 권한, 트랜잭션은 백엔드가 판단하고, 저장소와 외부 클라이언트는 그 경계 밖에 구현합니다. 인증이 필요한 기능에서는 서버가 검증한 사용자로 권한을 판단합니다. BFF가 받은 사용자 입력은 권한의 근거로 쓰지 않습니다.

Spring Boot에서는 실행 모듈과 도메인을 분리하고, 저장소와 외부 연동이 필요한 서비스에서 해당 어댑터를 구성합니다.
