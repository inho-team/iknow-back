package example;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import tools.jackson.databind.json.JsonMapper;

class ContractTest {
    @Test
    void publishedModulesKeepTheProblemContractWithoutServletClasses() throws Exception {
        try (var app = SpringApplication.run(
                ExampleApplication.class, "--server.port=0", "--server.address=127.0.0.1")) {
            var origin = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
            verify(origin + "/notes/1", 404, "NOTE_NOT_FOUND");
            verify(origin + "/private", 401, "UNAUTHORIZED");
        }
    }

    private static void verify(String uri, int status, String code) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(uri))
                .header("X-Request-Id", "verify-42")
                .build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), response.body());
        var headers = response.headers();
        assertEquals(List.of("application/problem+json"), headers.allValues("Content-Type"));
        assertEquals(List.of("no-store"), headers.allValues("Cache-Control"));
        assertEquals(List.of("verify-42"), headers.allValues("X-Request-Id"));
        assertEquals(List.of("DENY"), headers.allValues("X-Frame-Options"));
        assertEquals(List.of("no-referrer"), headers.allValues("Referrer-Policy"));
        var body = JsonMapper.builder().build().readTree(response.body());
        assertEquals(code, body.path("code").asString());
        assertEquals("verify-42", body.path("requestId").asString());
    }
}
