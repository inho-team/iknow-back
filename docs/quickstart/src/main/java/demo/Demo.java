package demo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Demo {
    public static void main(String[] args) throws Exception {
        try (var context = SpringApplication.run(Demo.class, "--server.port=0", "--server.address=127.0.0.1")) {
            String port = context.getEnvironment().getRequiredProperty("local.server.port");
            URI uri = URI.create("http://127.0.0.1:" + port + "/sample-note");
            var request = HttpRequest.newBuilder(uri).GET().build();
            var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
            String contentType = response.headers().firstValue("Content-Type").orElseThrow();
            String body = response.body();
            if (response.statusCode() != 404 || !contentType.startsWith("application/problem+json")
                    || requestId.isBlank() || !body.contains("\"code\":\"NOTE_NOT_FOUND\"")
                    || !body.contains("\"requestId\":\"" + requestId + "\"")) {
                throw new AssertionError("Expected the sample problem with a matching request ID");
            }
            System.out.println("Verified HTTP 404, NOTE_NOT_FOUND and X-Request-Id");
        }
    }
}
