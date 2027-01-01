# WebFlux 서비스에서 웹 표준 사용하기

`iknow-back-webflux`는 [Spring MVC 모듈](spring.md#오류-응답과-요청-id)과 같은 오류 응답과 요청 ID 계약을 WebFlux에 제공합니다. 보안 헤더는 기존 `iknow-back-security-headers`가 서블릿과 WebFlux를 모두 지원합니다. 1.9.0 후보부터 사용할 수 있습니다.

```groovy
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.9.0')
    implementation 'run.iknow.back:iknow-back-webflux'
    implementation 'run.iknow.back:iknow-back-security-headers'
}
```

```properties
iknow.problem-details.enabled=true
iknow.request-id.enabled=true
iknow.request-id.trust-incoming=true
iknow.security-headers.enabled=true
```

세 기능은 기본적으로 꺼져 있고 각각 켤 수 있습니다. 서블릿 앱에는 적용되지 않습니다. `iknow-back-webflux`는 `ApiException`과 로그 설정을 함께 쓰기 위해 `iknow-back-web-mvc`를 가져옵니다. 이 JAR은 서블릿이나 Spring MVC 의존성을 추가하지 않습니다.

## 오류 응답

| 상황 | HTTP 상태와 `code` |
| --- | --- |
| `run.iknow.back.web.ApiException` | 지정한 상태와 코드 |
| `WebExchangeBindException`, 메서드 파라미터 검증 실패 | 400 · `VALIDATION_FAILED`, `errors` 포함 |
| `DataBufferLimitException`, 이 예외가 원인인 본문 읽기 오류 | 413 · `PAYLOAD_TOO_LARGE` |
| `DecodingException`, 해석할 수 없는 JSON | 400 · `BAD_REQUEST` |
| `ResponseStatusException` | 지정한 상태 · HTTP 상태 이름. 이름이 없으면 `HTTP_499`처럼 표시 |
| `ServerErrorException`과 처리하지 않은 예외 | 500 · `INTERNAL_ERROR`. 예외 메시지는 로그에만 기록 |

`ResponseStatusException`의 `reason`은 MVC와 같이 `detail`에 들어갑니다. 사용자에게 보여도 되는 문구만 넣습니다. `@ResponseStatus`가 붙은 예외와 Spring Security 예외는 기존 처리 경로를 따릅니다. 서비스가 WebFlux용 `ResponseEntityExceptionHandler` 빈을 등록하면 이 처리기는 등록되지 않습니다.

본문 상한은 Boot의 `spring.http.codecs.max-in-memory-size`로 정합니다. MVC용 `iknow.json-limit.*`은 WebFlux에 적용되지 않습니다.

## 보안 체인의 401과 403

Spring Security가 있으면 `ProblemSecurityHandler` 빈을 제공합니다. 보안 체인은 서비스가 소유하므로 직접 연결합니다.

```java
@Bean
SecurityWebFilterChain security(ServerHttpSecurity http, ProblemSecurityHandler problems) {
    return http.exceptionHandling(errors -> errors
                    .authenticationEntryPoint(problems)
                    .accessDeniedHandler(problems))
            .authorizeExchange(exchanges -> exchanges.anyExchange().authenticated())
            .build();
}
```

응답 코드는 `UNAUTHORIZED`와 `FORBIDDEN`입니다. 직접 만든 `AuthenticationWebFilter`에는 `new ServerAuthenticationEntryPointFailureHandler(problems)`를 실패 처리기로 지정합니다. CSRF 거부는 Spring Security의 CSRF 설정에서 `accessDeniedHandler(problems)`를 따로 지정합니다. `WWW-Authenticate`는 추가하지 않으므로 인증 방식을 알려야 하는 서비스는 이 처리기를 호출하기 전에 헤더를 설정합니다.

요청 제한처럼 컨트롤러보다 먼저 응답하는 필터는 `ProblemResponseWriter`를 사용합니다. 필터가 던진 예외는 `ReactiveProblemDetailsHandler`를 거치지 않고 Boot의 오류 처리기로 전달됩니다.

```java
return writer.write(exchange, new ApiException(429, "TOO_MANY_REQUESTS", "잠시 후 다시 시도해 주세요."));
```

## 요청 ID와 로그

요청 ID 규칙은 MVC와 같습니다. 값은 `X-Request-Id` 응답 헤더, 교환 속성 `ReactiveRequestIdFilter.ATTRIBUTE`, Reactor Context와 MDC의 `requestId` 키에 들어갑니다. 요청 헤더는 바꾸지 않습니다. 검증한 값은 교환 속성에서 읽습니다.

필터 순서는 `Ordered.HIGHEST_PRECEDENCE + 10`으로 Spring Security보다 앞섭니다. 그래서 401과 403에도 헤더가 포함됩니다.

스레드가 바뀌어도 MDC를 유지하기 위해 Reactor의 자동 컨텍스트 전파를 켭니다. 이 설정은 JVM 전체에 적용되며 다른 `ThreadLocalAccessor`에도 영향을 줍니다. 끄려면 `spring.reactor.context-propagation=limited`를 지정합니다. 이때 요청 ID는 MDC에 자동으로 들어가지 않습니다.

## 보안 헤더

항목별 설정은 [HTTP 보호 설정](spring.md#120부터-지원하는-http-보호-설정)과 같습니다. 응답을 보내기 직전에 없는 헤더만 추가합니다. Spring Security나 서비스가 정한 값은 유지되며 중복되지 않습니다. 예를 들어 Spring Security에서 `X-Frame-Options: SAMEORIGIN`을 지정하면 그 값이 남습니다.

[독립 소비 예제](../spring/example-webflux/build.gradle)는 서블릿 의존성 없이 오류, 요청 ID, 보안 헤더를 확인합니다.
