package run.iknow.back.webflux;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.header.XFrameOptionsServerHttpHeadersWriter;
import org.springframework.security.web.server.util.matcher.NegatedServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerErrorException;
import reactor.core.publisher.Mono;
import run.iknow.back.web.ApiException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class WebFluxStandardsTest {
    private static final String PROBLEMS = "iknow.problem-details.enabled=true";
    private static final String REQUEST_IDS = "iknow.request-id.enabled=true";

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    record NoteRequest(@NotBlank(message = "제목을 입력하세요.") String title) {}

    @ResponseStatus(HttpStatus.GONE)
    static class GoneException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @RestController
    static class SampleController {
        @GetMapping("/notes/1")
        Mono<String> note() {
            return Mono.error(new ApiException(404, "NOTE_NOT_FOUND", "메모를 찾을 수 없습니다."));
        }

        @PostMapping("/notes")
        Mono<String> create(@Valid @RequestBody Mono<NoteRequest> request) {
            return request.map(NoteRequest::title);
        }

        @GetMapping("/search")
        String search(@RequestParam @Min(1) int size) {
            return Integer.toString(size);
        }

        @GetMapping("/fail")
        Mono<String> fail(@RequestParam String kind) {
            return Mono.error(
                    switch (kind) {
                        case "buffer" -> new DataBufferLimitException("secret limit");
                        case "nested-buffer" -> new DecodingException(
                                "secret", new DataBufferLimitException("secret limit"));
                        case "decoding" -> new DecodingException("secret part");
                        case "status" -> new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리했습니다.");
                        case "unknown-status" -> new ResponseStatusException(
                                org.springframework.http.HttpStatusCode.valueOf(499));
                        case "server" -> new ServerErrorException("secret signature", (Throwable) null);
                        case "gone" -> new GoneException();
                        case "denied" -> new AccessDeniedException("secret rule");
                        default -> new IllegalStateException("jdbc password=secret");
                    });
        }

        @GetMapping("/mdc")
        Mono<String> mdc() {
            return Mono.delay(Duration.ofMillis(5)).map(tick -> {
                LoggerFactory.getLogger(SampleController.class).info("correlation probe");
                return Thread.currentThread().getName() + "|" + MDC.get(ReactiveRequestIdFilter.CONTEXT_KEY);
            });
        }

        @GetMapping("/private")
        String privatePage() {
            return "private";
        }

        @GetMapping("/admin")
        String admin() {
            return "admin";
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(SampleController.class)
    static class SampleApplication {
        @Bean
        MapReactiveUserDetailsService users() {
            return new MapReactiveUserDetailsService(User.withUsername("reader")
                    .password("{noop}reader")
                    .roles("READER")
                    .build());
        }

        @Bean
        SecurityWebFilterChain security(ServerHttpSecurity http, ObjectProvider<ProblemSecurityHandler> problems) {
            // The body and method tests post to /notes without a token, so only that path is outside the chain.
            http.securityMatcher(new NegatedServerWebExchangeMatcher(ServerWebExchangeMatchers.pathMatchers("/notes")))
                    .httpBasic(Customizer.withDefaults())
                    .headers(headers -> headers.frameOptions(
                            frame -> frame.mode(XFrameOptionsServerHttpHeadersWriter.Mode.SAMEORIGIN)))
                    .authorizeExchange(exchanges -> exchanges
                            .pathMatchers("/private")
                            .authenticated()
                            .pathMatchers("/admin")
                            .hasRole("ADMIN")
                            .anyExchange()
                            .permitAll());
            problems.ifAvailable(handler -> http.csrf(csrf -> csrf.accessDeniedHandler(handler))
                    .exceptionHandling(
                            errors -> errors.authenticationEntryPoint(handler).accessDeniedHandler(handler)));
            return http.build();
        }
    }

    private static ConfigurableApplicationContext start(String... properties) {
        return new SpringApplicationBuilder(SampleApplication.class)
                .web(WebApplicationType.REACTIVE)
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

    private HttpResponse<String> post(ConfigurableApplicationContext app, String type, String body) throws Exception {
        return send(
                app,
                HttpRequest.newBuilder().header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofString(body)),
                "/notes");
    }

    private static HttpRequest.Builder reader() {
        var credentials = Base64.getEncoder().encodeToString("reader:reader".getBytes(StandardCharsets.UTF_8));
        return HttpRequest.newBuilder().header("Authorization", "Basic " + credentials);
    }

    private JsonNode problem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(List.of("no-store"), response.headers().allValues("Cache-Control"));
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/problem+json"));
        assertFalse(response.body().contains("secret"), response.body());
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
        assertEquals(response.uri().getPath(), body.path("instance").asString());
        return body;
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

    @Test
    void writesApiValidationAndRoutingErrorsAsProblemDetails() throws Exception {
        try (var app = start(PROBLEMS)) {
            var missing = problem(get(app, "/notes/1"), 404, "NOTE_NOT_FOUND");
            assertEquals("메모를 찾을 수 없습니다.", missing.path("detail").asString());
            assertFalse(missing.has("requestId"));

            var error = problem(post(app, "application/json", "{\"title\":\" \"}"), 400, "VALIDATION_FAILED")
                    .path("errors")
                    .get(0);
            assertEquals("title", error.path("field").asString());
            assertEquals("NotBlank", error.path("code").asString());
            assertEquals("제목을 입력하세요.", error.path("message").asString());

            var parameter = problem(get(app, "/search?size=0"), 400, "VALIDATION_FAILED")
                    .path("errors")
                    .get(0);
            assertEquals("size", parameter.path("field").asString());
            assertEquals("Min", parameter.path("code").asString());

            problem(post(app, "application/json", "{broken"), 400, "BAD_REQUEST");
            problem(post(app, "text/plain", "title"), 415, "UNSUPPORTED_MEDIA_TYPE");
            problem(get(app, "/search"), 400, "BAD_REQUEST");
            problem(get(app, "/unknown"), 404, "NOT_FOUND");
            var method = send(app, HttpRequest.newBuilder().DELETE(), "/notes");
            problem(method, 405, "METHOD_NOT_ALLOWED");
            assertEquals("POST", method.headers().firstValue("Allow").orElseThrow());
        }
    }

    @Test
    void mapsCodecStatusAndUnexpectedFailuresWithoutInternalDetails() throws Exception {
        try (var app = start(PROBLEMS, "spring.http.codecs.max-in-memory-size=32B")) {
            var oversized = post(app, "application/json", "{\"title\":\"" + "a".repeat(64) + "\"}");
            assertEquals(
                    "요청 본문이 너무 큽니다.",
                    problem(oversized, 413, "PAYLOAD_TOO_LARGE").path("detail").asString());
            problem(get(app, "/fail?kind=buffer"), 413, "PAYLOAD_TOO_LARGE");
            problem(get(app, "/fail?kind=nested-buffer"), 413, "PAYLOAD_TOO_LARGE");
            problem(get(app, "/fail?kind=decoding"), 400, "BAD_REQUEST");
            var conflict = problem(get(app, "/fail?kind=status"), 409, "CONFLICT");
            assertEquals("이미 처리했습니다.", conflict.path("detail").asString());
            problem(get(app, "/fail?kind=unknown-status"), 499, "HTTP_499");
            problem(get(app, "/fail?kind=server"), 500, "INTERNAL_ERROR");
            problem(get(app, "/fail?kind=boom"), 500, "INTERNAL_ERROR");
            assertEquals(410, get(app, "/fail?kind=gone").statusCode());
        }
    }

    @Test
    void writesSecurityRejectionsAsProblemDetailsWithRequestIds() throws Exception {
        try (var app = start(PROBLEMS, REQUEST_IDS)) {
            var anonymous = send(
                    app,
                    HttpRequest.newBuilder().header("X-Request-Id", "bff-1").header("Accept", "text/html"),
                    "/private");
            assertEquals(
                    "bff-1",
                    problem(anonymous, 401, "UNAUTHORIZED").path("requestId").asString());
            assertEquals(List.of("bff-1"), anonymous.headers().allValues("X-Request-Id"));

            var forbidden = send(app, reader(), "/admin");
            var requestId = forbidden.headers().firstValue("X-Request-Id").orElseThrow();
            assertEquals(
                    requestId,
                    problem(forbidden, 403, "FORBIDDEN").path("requestId").asString());

            problem(send(app, reader(), "/fail?kind=denied"), 403, "FORBIDDEN");
            var withoutCsrfToken = reader().POST(HttpRequest.BodyPublishers.noBody());
            problem(send(app, withoutCsrfToken, "/private"), 403, "FORBIDDEN");
            assertEquals("private", send(app, reader(), "/private").body());
        }
    }

    @Test
    void addsOnlyHeadersThatSpringSecurityDidNotSet() throws Exception {
        try (var app = start(PROBLEMS, "iknow.security-headers.enabled=true")) {
            for (var path : List.of("/private", "/notes/1", "/mdc")) {
                var headers = get(app, path).headers();
                assertEquals(List.of("SAMEORIGIN"), headers.allValues("X-Frame-Options"), path);
                assertEquals(List.of("nosniff"), headers.allValues("X-Content-Type-Options"), path);
                assertEquals(List.of("no-referrer"), headers.allValues("Referrer-Policy"), path);
                assertEquals(
                        List.of("default-src 'none'; frame-ancestors 'none'"),
                        headers.allValues("Content-Security-Policy"),
                        path);
                assertEquals(1, headers.allValues("Cache-Control").size(), path);
            }
        }
    }

    @Test
    void propagatesRequestIdsAcrossThreadsToResponsesLogsAndProblems() throws Exception {
        try (var app = start(PROBLEMS, REQUEST_IDS)) {
            var original = System.out;
            var logs = new ByteArrayOutputStream();
            HttpResponse<String> echoed;
            try (var capture = new PrintStream(logs, true, StandardCharsets.UTF_8)) {
                System.setOut(capture);
                echoed = send(app, HttpRequest.newBuilder().header("X-Request-Id", "bff-123.a"), "/mdc");
            } finally {
                System.setOut(original);
            }
            assertEquals(
                    "bff-123.a", echoed.headers().firstValue("X-Request-Id").orElseThrow());
            assertTrue(echoed.body().startsWith("parallel-"), echoed.body());
            assertTrue(echoed.body().endsWith("|bff-123.a"), echoed.body());
            var output = logs.toString(StandardCharsets.UTF_8);
            assertTrue(
                    output.lines()
                            .anyMatch(
                                    line -> line.contains("requestId=bff-123.a") && line.contains("correlation probe")),
                    output);

            for (var invalid : List.of("bad id", "-leading", "a".repeat(129))) {
                var replaced = send(app, HttpRequest.newBuilder().header("X-Request-Id", invalid), "/notes/1");
                var generated = replaced.headers().firstValue("X-Request-Id").orElseThrow();
                assertTrue(generated.matches("[0-9a-f-]{36}"), generated);
                assertEquals(
                        generated,
                        problem(replaced, 404, "NOTE_NOT_FOUND")
                                .path("requestId")
                                .asString());
            }
        }
        try (var app = start(REQUEST_IDS, "iknow.request-id.trust-incoming=false")) {
            var response = send(app, HttpRequest.newBuilder().header("X-Request-Id", "spoofed"), "/mdc");
            assertNotEquals(
                    "spoofed", response.headers().firstValue("X-Request-Id").orElseThrow());
        }
    }

    @Test
    void staysOffUntilEnabledAndYieldsToServiceHandlers() throws Exception {
        try (var app = start()) {
            assertTrue(app.getBeansOfType(ReactiveProblemDetailsHandler.class).isEmpty());
            assertTrue(app.getBeansOfType(ReactiveRequestIdFilter.class).isEmpty());
            assertTrue(app.getBeansOfType(ProblemSecurityHandler.class).isEmpty());
            var response = get(app, "/notes/1");
            assertEquals(500, response.statusCode());
            assertTrue(response.headers().firstValue("X-Request-Id").isEmpty());
        }
        try (var app = start(PROBLEMS, "spring.webflux.problemdetails.enabled=true")) {
            assertEquals(
                    1,
                    app.getBeansOfType(
                                    org.springframework.web.reactive.result.method.annotation
                                            .ResponseEntityExceptionHandler.class)
                            .size());
            problem(get(app, "/notes/1"), 404, "NOTE_NOT_FOUND");
        }
    }
}
