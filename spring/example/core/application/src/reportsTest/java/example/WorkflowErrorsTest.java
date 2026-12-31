package example;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorkflowErrorsTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String credentials = "{\"username\":\"tester\",\"password\":\"" + UUID.randomUUID() + "\"}";
    private ConfigurableApplicationContext app;
    private URI base;
    private String token;
    private String org;

    @BeforeAll
    void start() throws Exception {
        app = new SpringApplicationBuilder(ExampleApplication.class)
                .run(
                        "--server.port=0",
                        "--server.address=127.0.0.1",
                        "--spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID(),
                        "--spring.sql.init.mode=always",
                        "--example.workflows.enabled=true",
                        "--example.workflows.registration=true",
                        "--iknow.problem-details.enabled=true",
                        "--iknow.request-id.enabled=true");
        base = URI.create(
                "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port") + "/api/v1/");
        assertEquals(201, send("POST", "accounts", credentials, false).statusCode());
        token = json.readTree(send("POST", "session", credentials, false).body())
                .required("token")
                .asString();
        org = json.readTree(send("POST", "organizations", "{\"name\":\"Team\"}", true)
                        .body())
                .required("id")
                .asString();
    }

    @AfterAll
    void stop() {
        if (app != null) app.close();
    }

    private HttpResponse<String> send(String method, String path, @Nullable String body, boolean authenticated)
            throws Exception {
        var builder = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(10))
                .header("X-Request-Id", "workflow-check")
                .header("Content-Type", "application/json");
        if (authenticated) builder.header("Authorization", "Bearer " + token);
        return client.send(
                builder.method(
                                method,
                                body == null
                                        ? HttpRequest.BodyPublishers.noBody()
                                        : HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private void problem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
        var body = json.readTree(response.body());
        assertEquals(status, body.required("status").asInt());
        assertEquals(code, body.required("code").asString());
        assertFalse(body.required("detail").asString().isBlank());
        assertEquals("workflow-check", body.required("requestId").asString());
    }

    @Test
    void noteProblemsNegotiateLanguageWithoutChangingTheContract() throws Exception {
        noteProblem("ko-KR", "ko", "메모를 찾을 수 없습니다.");
        noteProblem("en-US", "en", "Note not found.");
        noteProblem("fr", "en", "Note not found.");
        noteProblem("ko;q=0, en;q=1", "en", "Note not found.");
        noteProblem(null, "en", "Note not found.");
    }

    private void noteProblem(@Nullable String requested, String language, String detail) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve("notes/x"))
                .header("X-Request-Id", "workflow-check")
                .header("Authorization", "Bearer " + token);
        if (requested != null) request.header("Accept-Language", requested);
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        problem(response, 404, "NOTE_NOT_FOUND");
        assertEquals(language, response.headers().firstValue("Content-Language").orElse(""));
        assertTrue(response.headers().allValues("Vary").stream().anyMatch(v -> v.contains("Accept-Language")));
        assertEquals(detail, json.readTree(response.body()).required("detail").asString());
    }

    @Test
    void workflowProblems() {
        assertAll(
                () -> problem(send("GET", "notes/x", null, true), 404, "NOTE_NOT_FOUND"),
                () -> problem(send("GET", "report-jobs/x", null, true), 404, "JOB_NOT_FOUND"),
                () -> problem(send("GET", "report-jobs/x/result", null, true), 404, "REPORT_NOT_FOUND"),
                () -> problem(send("POST", "session", "{}", false), 401, "UNAUTHORIZED"),
                () -> problem(send("POST", "accounts", credentials, false), 409, "USERNAME_TAKEN"),
                () -> problem(
                        send("PUT", "organizations/none/members/repro", "{\"role\":\"viewer\"}", true),
                        403,
                        "FORBIDDEN"));
    }

    @Test
    void logoutIsIdempotentWithoutAValidToken() throws Exception {
        for (String authorization : new String[] {"", "Bearer bad", "Bearer " + UUID.randomUUID()}) {
            var request = HttpRequest.newBuilder(base.resolve("session")).DELETE();
            if (!authorization.isEmpty()) request.header("Authorization", authorization);
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(204, response.statusCode());
            assertTrue(response.body().isEmpty());
            assertTrue(response.headers().firstValue("WWW-Authenticate").isEmpty());
        }
    }

    @Test
    void authenticationHeaders() throws Exception {
        for (String path : new String[] {"notes/x", "organizations"}) {
            var response = send("GET", path, null, false);
            problem(response, 401, "UNAUTHORIZED");
            assertEquals(
                    "Bearer", response.headers().firstValue("WWW-Authenticate").orElse(""), path);
            assertEquals(
                    "no-store", response.headers().firstValue("Cache-Control").orElse(""), path);
        }
        var forbidden = send("PUT", "organizations/none/members/repro", "{\"role\":\"viewer\"}", true);
        problem(forbidden, 403, "FORBIDDEN");
        assertEquals("no-store", forbidden.headers().firstValue("Cache-Control").orElse(""));
        assertTrue(forbidden.headers().firstValue("WWW-Authenticate").isEmpty());
    }

    @Test
    void rateLimitRetainsRetryHeader() throws Exception {
        for (int i = 0; i < 5; i++) {
            problem(send("POST", "report-jobs", "{}", true), 400, "INVALID_IDEMPOTENCY_KEY");
        }
        var limited = send("POST", "report-jobs", "{}", true);
        problem(limited, 429, "RATE_LIMITED");
        assertTrue(limited.headers().firstValueAsLong("Retry-After").orElseThrow() > 0);
    }

    @Test
    void strictOrganizationInputs() {
        String member = "organizations/" + org + "/members/tester";
        assertAll(
                () -> assertEquals(
                        400,
                        send("POST", "organizations", "{\"name\":123}", true).statusCode()),
                () -> assertEquals(
                        400,
                        send("POST", "organizations", "{\"name\":\"x\",\"zzz\":\"y\"}", true)
                                .statusCode()),
                () -> assertEquals(
                        400,
                        send("POST", "organizations", "{\"name\":123,\"zzz\":\"y\"}", true)
                                .statusCode()),
                () -> assertEquals(
                        400, send("PUT", member, "{\"role\":123}", true).statusCode()),
                () -> assertEquals(
                        400,
                        send("PUT", member, "{\"role\":\"viewer\",\"zzz\":\"y\"}", true)
                                .statusCode()));
    }
}
