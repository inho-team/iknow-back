# iknow-back

[한국어](README.md) · [Apache-2.0 source](LICENSE) · [Maven Central 1.9.0](https://central.sonatype.com/artifact/run.iknow.back/iknow-back-bom/1.9.0) · [Korean module guide](docs/spring.md)

Use individual Spring Boot modules to give services the same problem responses, request IDs and security headers. Data modules cover pagination, audit fields, soft deletion, optimistic locking, idempotency and search. Choose MVC or WebFlux to match the server. Applications supply authorization, transaction boundaries and data ownership checks.

**Choose a version first.** The published 1.9.0 artifacts retain their internal-use terms. Use the Central example only with permission for those artifacts. For the Apache-2.0 source, build the 1.10.0 candidate locally as described below. The candidate adds tenant isolation.

## Five-minute MVC quickstart

To run the [standalone example](docs/quickstart) from the repository root, use `./spring/gradlew -p docs/quickstart run` with JDK 17. For a locally built candidate, append `-Pcandidate`. The sample starts on a random loopback port, checks the response and closes automatically.

Start in a Spring Boot 4.1.1 Gradle project with Java 17, Spring Web MVC and Boot dependency management. Use a clean sample app without custom security or exception handlers. No database is needed.

Add these dependencies to `build.gradle` (Groovy).

```groovy
repositories { mavenCentral() }
dependencies {
    implementation platform('run.iknow.back:iknow-back-bom:1.9.0')
    implementation 'run.iknow.back:iknow-back-web-mvc'
}
```

In `src/main/resources/application.properties`, enable both features and generate a fresh ID for each incoming request.

```properties
iknow.problem-details.enabled=true
iknow.request-id.enabled=true
iknow.request-id.trust-incoming=false
```

Create `DemoController.java` next to your application class. Adjust the package to match it.

```java
package demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import run.iknow.back.web.ApiException;

@RestController
public class DemoController {
    @GetMapping("/sample-note")
    public String note() {
        throw new ApiException(404, "NOTE_NOT_FOUND", "Note not found.");
    }
}
```

Run `./gradlew bootRun`. In a second terminal run `curl -i http://localhost:8080/sample-note`. Expect HTTP 404, content type `application/problem+json` and an `X-Request-Id` header. The JSON includes `"code":"NOTE_NOT_FOUND"`, `"status":404` and a `requestId` matching that header. If you get the default Boot error page, check the module and both enabled properties.

### Build the Apache-2.0 candidate

From this repository, follow the [candidate build steps](docs/development.md#변경을-검증하는-방법) with JDK 17. In the consuming build, add `maven { url = uri('/absolute/path/to/iknow-back/spring/build/repository') }` inside `repositories` before `mavenCentral()`. Change the BOM version to `1.10.0`. Keep the application code and properties above.

## Compatibility

| Component | Tested scope |
| --- | --- |
| Java | JDK 17 for compilation and CI. Earlier standalone checks ran on JDK 21. Keep JDK 17 available for the toolchain. |
| Spring Boot | 4.0.6 and 4.1.1. Boot 3.x is unverified. |
| Storage | JDBC, MyBatis and JPA, each with H2 and PostgreSQL 18 on both Boot versions. The web-only example needs none of them. |
| Example migrations | 1.5.0 adds V6 (soft deletion). 1.9.0 includes V7 (version checks) and V8 (idempotency). The 1.10.0 candidate adds V9 (tenant notes). |

Importing the BOM does not run migrations. See the [migration guide](docs/migrations.md), [CI matrix](.github/workflows/check.yml), [upgrade policy](docs/versioning.md) and [roadmap](docs/roadmap.md) for the full procedures in Korean.
