package example;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;

class ContractTest {
    static Stream<Arguments> settings() {
        return Stream.of(
                Arguments.of(false, false),
                Arguments.of(true, false),
                Arguments.of(false, true),
                Arguments.of(true, true));
    }

    @ParameterizedTest
    @MethodSource("settings")
    void servesHealthWithSelectedFeatures(boolean clock, boolean headers) throws Exception {
        var builder = new SpringApplicationBuilder(ExampleApplication.class);
        if (clock) builder.properties("iknow.clock.enabled=true");
        if (headers) builder.properties("iknow.security-headers.enabled=true");

        if (clock && headers) builder.properties("iknow.clock.zone=Asia/Seoul");

        try (var app = builder.run("--server.port=0", "--server.address=127.0.0.1")) {
            assertEquals(clock ? 1 : 0, app.getBeansOfType(Clock.class).size());
            if (clock)
                assertEquals(
                        headers ? java.time.ZoneId.of("Asia/Seoul") : ZoneOffset.UTC,
                        app.getBean(Clock.class).getZone());
            var port = app.getEnvironment().getRequiredProperty("local.server.port");
            var origin = URI.create("http://127.0.0.1:" + port);
            var client = HttpClient.newHttpClient();
            var request = HttpRequest.newBuilder(origin.resolve("/health")).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("{\"status\":\"ok\"}", response.body());
            assertTrue(
                    response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
            assertEquals(
                    headers ? "DENY" : "",
                    response.headers().firstValue("X-Frame-Options").orElse(""));
            assertEquals(
                    headers ? "nosniff" : "",
                    response.headers().firstValue("X-Content-Type-Options").orElse(""));

            var readiness = client.send(
                    HttpRequest.newBuilder(origin.resolve("/ready")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, readiness.statusCode());
            assertEquals("{\"status\":\"ok\"}", readiness.body());
            assertEquals(
                    "no-store", readiness.headers().firstValue("Cache-Control").orElseThrow());
        }
    }

    static class CustomClock {
        @Bean
        Clock serviceClock() {
            return Clock.fixed(java.time.Instant.EPOCH, ZoneOffset.UTC);
        }
    }

    @org.junit.jupiter.api.Test
    void keepsServiceClock() {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class, CustomClock.class)
                .run("--spring.main.web-application-type=none", "--iknow.clock.enabled=true")) {
            assertEquals(java.time.Instant.EPOCH, app.getBean(Clock.class).instant());
        }
    }
}
