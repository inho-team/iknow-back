package example;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import tools.jackson.databind.json.JsonMapper;

class ProblemContractTest {
    @Test
    void reportsUnknownRoutesAsProblemDetailsWithTheCallerRequestId() throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .properties("iknow.problem-details.enabled=true", "iknow.request-id.enabled=true")
                .run("--server.port=0", "--server.address=127.0.0.1")) {
            var port = app.getEnvironment().getRequiredProperty("local.server.port");
            var client = HttpClient.newHttpClient();
            var missing = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/missing"))
                            .header("X-Request-Id", "bff-1")
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, missing.statusCode());
            assertTrue(
                    missing.headers().firstValue("Content-Type").orElseThrow().startsWith("application/problem+json"));
            assertEquals("bff-1", missing.headers().firstValue("X-Request-Id").orElseThrow());
            var body = JsonMapper.builder().build().readTree(missing.body());
            assertEquals("NOT_FOUND", body.path("code").asString());
            assertEquals("bff-1", body.path("requestId").asString());

            var health = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals("{\"status\":\"ok\"}", health.body());
        }
    }
}
