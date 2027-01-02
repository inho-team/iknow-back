package run.iknow.back.headers;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

class ReactiveSecurityHeadersTest {
    private static final String CSP = "Content-Security-Policy";

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class App {
        @Bean
        RouterFunction<ServerResponse> routes() {
            return RouterFunctions.route()
                    .GET("/own", request -> ServerResponse.ok()
                            .header(CSP, "default-src 'self'")
                            .build())
                    .build();
        }
    }

    private static HttpHeaders get(String port, String path, int status) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + path);
        var response = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.discarding());
        assertEquals(status, response.statusCode());
        return response.headers();
    }

    @Test
    void protectsErrorsKeepsServiceValuesAndSupportsOptOut() throws Exception {
        for (String mode : new String[] {"off", "on", "custom"}) {
            boolean enabled = !mode.equals("off");
            try (var app = new SpringApplicationBuilder(App.class)
                    .web(WebApplicationType.REACTIVE)
                    .run(
                            "--server.port=0",
                            "--server.address=127.0.0.1",
                            "--iknow.security-headers.enabled=" + enabled,
                            "--iknow.security-headers.csp=" + mode.equals("on"))) {
                var port = app.getEnvironment().getRequiredProperty("local.server.port");
                var headers = get(port, "/missing", 404);
                assertEquals(
                        enabled ? List.of("nosniff") : List.of(), headers.allValues("X-Content-Type-Options"), mode);
                assertEquals(enabled ? List.of("DENY") : List.of(), headers.allValues("X-Frame-Options"), mode);
                assertEquals(enabled ? List.of("no-referrer") : List.of(), headers.allValues("Referrer-Policy"), mode);
                assertEquals(
                        mode.equals("on") ? List.of("default-src 'none'; frame-ancestors 'none'") : List.of(),
                        headers.allValues(CSP),
                        mode);
                assertTrue(headers.firstValue("Strict-Transport-Security").isEmpty());
                assertEquals(
                        List.of("default-src 'self'"), get(port, "/own", 200).allValues(CSP), mode);
            }
        }
    }
}
