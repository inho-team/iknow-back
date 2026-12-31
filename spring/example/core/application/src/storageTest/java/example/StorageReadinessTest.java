package example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.builder.SpringApplicationBuilder;

class StorageReadinessTest {
    @Test
    void readinessRecoversWhenTheDatabaseConnectionIsReturned() throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .run(
                        "--server.port=0",
                        "--server.address=127.0.0.1",
                        "--spring.datasource.hikari.maximum-pool-size=1",
                        "--spring.datasource.hikari.minimum-idle=0")) {
            var port = app.getEnvironment().getRequiredProperty("local.server.port");
            var origin = URI.create("http://127.0.0.1:" + port);
            var client = HttpClient.newHttpClient();
            assertStatus(client, origin.resolve("/ready"), 200, "{\"status\":\"ok\"}");

            AvailabilityChangeEvent.publish(app, ReadinessState.REFUSING_TRAFFIC);
            assertStatus(client, origin.resolve("/ready"), 503, "{\"status\":\"unavailable\"}");
            assertStatus(client, origin.resolve("/health"), 200, "{\"status\":\"ok\"}");
            AvailabilityChangeEvent.publish(app, ReadinessState.ACCEPTING_TRAFFIC);
            // Holding the only connection makes the real pool reject new requests.
            try (var connection = app.getBean(DataSource.class).getConnection()) {
                assertFalse(connection.isClosed());
                var readiness = assertStatus(client, origin.resolve("/ready"), 503, "{\"status\":\"unavailable\"}");
                assertEquals(
                        "no-store",
                        readiness.headers().firstValue("Cache-Control").orElseThrow());
                assertStatus(client, origin.resolve("/health"), 200, "{\"status\":\"ok\"}");
            }

            long recoveryStart = System.nanoTime();
            assertStatus(client, origin.resolve("/ready"), 200, "{\"status\":\"ok\"}");
            System.out.printf(
                    "readiness after pool release: %d ms%n",
                    Duration.ofNanos(System.nanoTime() - recoveryStart).toMillis());
        }
    }

    private static HttpResponse<String> assertStatus(HttpClient client, URI uri, int code, String body)
            throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(code, response.statusCode());
        assertEquals(body, response.body());
        return response;
    }
}
