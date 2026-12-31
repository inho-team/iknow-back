package run.iknow.back.headers;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Configuration;

class SecurityHeadersTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class App {}

    @Test
    void protectsErrorsAndSupportsOptOut() throws Exception {
        for (String mode : new String[] {"off", "on", "custom"}) {
            boolean enabled = !mode.equals("off");
            try (var app = new SpringApplicationBuilder(App.class)
                    .run(
                            "--server.port=0",
                            "--server.address=127.0.0.1",
                            "--iknow.security-headers.enabled=" + enabled,
                            "--iknow.security-headers.csp=" + mode.equals("on"))) {
                var uri = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port")
                        + "/missing");
                var response = HttpClient.newHttpClient()
                        .send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.discarding());
                assertEquals(404, response.statusCode());
                var headers = response.headers();
                assertEquals(
                        enabled ? "nosniff" : null,
                        headers.firstValue("X-Content-Type-Options").orElse(null));
                assertEquals(
                        enabled ? "DENY" : null,
                        headers.firstValue("X-Frame-Options").orElse(null));
                assertEquals(
                        enabled ? "no-referrer" : null,
                        headers.firstValue("Referrer-Policy").orElse(null));
                assertEquals(
                        mode.equals("on") ? "default-src 'none'; frame-ancestors 'none'" : null,
                        headers.firstValue("Content-Security-Policy").orElse(null));
                assertTrue(headers.firstValue("Strict-Transport-Security").isEmpty());
            }
        }
    }
}
