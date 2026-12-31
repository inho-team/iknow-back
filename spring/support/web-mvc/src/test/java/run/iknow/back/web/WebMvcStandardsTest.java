package run.iknow.back.web;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class WebMvcStandardsTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    record NoteRequest(@NotBlank(message = "제목을 입력하세요.") String title) {}

    @ResponseStatus(HttpStatus.GONE)
    static class GoneException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @RestController
    static class SampleController {
        @GetMapping("/notes/{id}")
        String note(@PathVariable long id) {
            throw new ApiException(404, "NOTE_NOT_FOUND", "메모를 찾을 수 없습니다.");
        }

        @PostMapping("/notes")
        String create(@Valid @RequestBody NoteRequest request) {
            return request.title();
        }

        @GetMapping("/search")
        String search(@RequestParam @Min(1) int size) {
            return Integer.toString(size);
        }

        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("jdbc password=secret");
        }

        @GetMapping("/gone")
        String gone() {
            throw new GoneException();
        }

        @GetMapping("/mdc")
        String mdc() {
            org.slf4j.LoggerFactory.getLogger(SampleController.class).info("correlation probe");
            return MDC.get(RequestIdFilter.MDC_KEY);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(SampleController.class)
    static class SampleApplication {}

    private static ConfigurableApplicationContext start(String... properties) {
        return new SpringApplicationBuilder(SampleApplication.class)
                .properties(properties)
                .run("--server.port=0", "--server.address=127.0.0.1");
    }

    private HttpResponse<String> send(ConfigurableApplicationContext app, HttpRequest.Builder builder, String path)
            throws Exception {
        var port = app.getEnvironment().getRequiredProperty("local.server.port");
        return client.send(
                builder.uri(URI.create("http://127.0.0.1:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(ConfigurableApplicationContext app, String path) throws Exception {
        return send(app, HttpRequest.newBuilder(), path);
    }

    private static void verifyFields(JsonNode schema, JsonNode body) {
        for (var key : schema.required("required")) assertTrue(body.has(key.asString()), key.asString());
        for (var key : body.propertyNames()) {
            var field = schema.required("properties").required(key);
            var value = body.required(key);
            switch (field.required("type").asString()) {
                case "integer" -> assertTrue(value.isIntegralNumber(), key);
                case "string" -> assertTrue(value.isString(), key);
                case "array" -> assertTrue(value.isArray(), key);
                default -> fail("Unknown problem field type for " + key);
            }
        }
    }

    private JsonNode problem(HttpResponse<String> response, int status, String code) {
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals(status, response.statusCode(), response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/problem+json"));
        var body = json.readTree(response.body());
        var schema = json.readTree(new java.io.File(System.getProperty("openapi.snapshot")))
                .required("components")
                .required("schemas")
                .required("Problem");
        verifyFields(schema, body);
        for (var error : body.path("errors")) {
            verifyFields(schema.required("properties").required("errors").required("items"), error);
        }
        assertEquals(status, body.path("status").asInt());
        assertEquals(code, body.path("code").asString());
        return body;
    }

    @Test
    void limitsFixedAndChunkedJsonOnly() throws Exception {
        try (var app = start("iknow.json-limit.enabled=true", "iknow.json-limit.bytes=16")) {
            String json = "{\"title\":\"abcd\"}";
            for (int size : new int[] {15, 16}) {
                var request = HttpRequest.newBuilder()
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(size == 16 ? json : json.replace("d", "")));
                assertEquals(200, send(app, request, "/notes").statusCode());
            }
            var body = HttpRequest.BodyPublishers.ofString(json + " ");
            for (var publisher : java.util.List.of(body, HttpRequest.BodyPublishers.fromPublisher(body))) {
                problem(
                        send(
                                app,
                                HttpRequest.newBuilder()
                                        .header("Content-Type", "application/json")
                                        .POST(publisher),
                                "/notes"),
                        413,
                        "PAYLOAD_TOO_LARGE");
            }
            assertEquals(
                    415,
                    send(
                                    app,
                                    HttpRequest.newBuilder()
                                            .header("Content-Type", "text/plain")
                                            .POST(body),
                                    "/notes")
                            .statusCode());
        }
    }

    @Test
    void writesApiValidationAndRoutingErrorsAsProblemDetails() throws Exception {
        try (var app = start("iknow.problem-details.enabled=true")) {
            var missing = problem(get(app, "/notes/1"), 404, "NOTE_NOT_FOUND");
            assertEquals("메모를 찾을 수 없습니다.", missing.path("detail").asString());

            var invalid = problem(
                    send(
                            app,
                            HttpRequest.newBuilder()
                                    .header("Content-Type", "application/json")
                                    .POST(HttpRequest.BodyPublishers.ofString("{\"title\":\" \"}")),
                            "/notes"),
                    400,
                    "VALIDATION_FAILED");
            var error = invalid.path("errors").get(0);
            assertEquals("title", error.path("field").asString());
            assertEquals("NotBlank", error.path("code").asString());
            assertEquals("제목을 입력하세요.", error.path("message").asString());

            var parameter = problem(get(app, "/search?size=0"), 400, "VALIDATION_FAILED");
            assertEquals("size", parameter.path("errors").get(0).path("field").asString());
            assertEquals("Min", parameter.path("errors").get(0).path("code").asString());

            problem(get(app, "/unknown"), 404, "NOT_FOUND");
            problem(send(app, HttpRequest.newBuilder().DELETE(), "/notes/1"), 405, "METHOD_NOT_ALLOWED");
            assertFalse(problem(get(app, "/notes/1"), 404, "NOTE_NOT_FOUND").has("requestId"));
        }
    }

    @Test
    void hidesUnexpectedFailuresAndLeavesAnnotatedStatusesAlone() throws Exception {
        try (var app = start("iknow.problem-details.enabled=true")) {
            var failure = get(app, "/boom");
            var body = problem(failure, 500, "INTERNAL_ERROR");
            assertFalse(failure.body().contains("secret"), failure.body());
            assertFalse(body.has("exception"));
            assertEquals(410, get(app, "/gone").statusCode());
        }
    }

    @Test
    void propagatesRequestIdsToResponsesLogsAndProblems() throws Exception {
        try (var app = start("iknow.problem-details.enabled=true", "iknow.request-id.enabled=true")) {
            var original = System.out;
            var logs = new java.io.ByteArrayOutputStream();
            HttpResponse<String> echoed;
            try (var capture = new java.io.PrintStream(logs, true, java.nio.charset.StandardCharsets.UTF_8)) {
                System.setOut(capture);
                echoed = send(app, HttpRequest.newBuilder().header("X-Request-Id", "bff-123.a"), "/mdc");
            } finally {
                System.setOut(original);
            }
            assertTrue(
                    logs.toString(java.nio.charset.StandardCharsets.UTF_8)
                            .lines()
                            .anyMatch(
                                    line -> line.contains("requestId=bff-123.a") && line.contains("correlation probe")),
                    logs.toString(java.nio.charset.StandardCharsets.UTF_8));
            assertEquals(
                    "bff-123.a", echoed.headers().firstValue("X-Request-Id").orElseThrow());
            assertEquals("bff-123.a", echoed.body());

            var replaced = send(app, HttpRequest.newBuilder().header("X-Request-Id", "bad idé"), "/notes/1");
            var generated = replaced.headers().firstValue("X-Request-Id").orElseThrow();
            assertTrue(generated.matches("[0-9a-f-]{36}"), generated);
            assertEquals(
                    generated,
                    problem(replaced, 404, "NOTE_NOT_FOUND").path("requestId").asString());
            assertNull(MDC.get(RequestIdFilter.MDC_KEY));
        }
        try (var app = start("iknow.request-id.enabled=true", "iknow.request-id.trust-incoming=false")) {
            var response = send(app, HttpRequest.newBuilder().header("X-Request-Id", "spoofed"), "/mdc");
            assertNotEquals(
                    "spoofed", response.headers().firstValue("X-Request-Id").orElseThrow());
        }
    }

    @Test
    void staysOffUntilEnabled() throws Exception {
        try (var app = start()) {
            assertTrue(app.getBeansOfType(ProblemDetailsHandler.class).isEmpty());
            assertTrue(app.getBeansOfType(RequestIdFilter.class).isEmpty());
            var response = get(app, "/notes/1");
            assertEquals(500, response.statusCode());
            assertTrue(response.headers().firstValue("X-Request-Id").isEmpty());
        }
    }
}
