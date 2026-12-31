package example;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class ActuatorContractTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    private HttpResponse<String> get(ConfigurableApplicationContext app, String path) throws Exception {
        var port = app.getEnvironment().getRequiredProperty("local.server.port");
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void assertHealthOnly(ConfigurableApplicationContext app, String base) throws Exception {
        var response = get(app, base + "/health");
        assertEquals(200, response.statusCode());
        var body = json.readTree(response.body());
        assertEquals("UP", body.path("status").asString());
        assertTrue(Set.of("status", "groups").containsAll(body.propertyNames()), body.propertyNames().toString());
        var discovery = get(app, base);
        assertEquals(200, discovery.statusCode());
        var links = json.readTree(discovery.body()).path("_links");
        assertTrue(links.has("health"));
        assertTrue(Set.of("self", "health", "health-path").containsAll(links.propertyNames()));
    }

    @Test
    void exposesOnlySelectedManagementEndpoints() throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1")) {
            if (Boolean.getBoolean("example.withActuator")) {
                assertHealthOnly(app, "/actuator");
            } else {
                assertEquals(404, get(app, "/actuator").statusCode());
                assertEquals(404, get(app, "/actuator/health").statusCode());
            }
            assertEquals(404, get(app, "/actuator/env").statusCode());
            assertEquals(404, get(app, "/actuator/configprops").statusCode());
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "example.withActuator", matches = "true")
    void respectsServiceManagementBasePath() throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1",
                        "--management.endpoints.web.base-path=/manage")) {
            var response = get(app, "/health");
            assertEquals(200, response.statusCode());
            assertEquals("{\"status\":\"ok\"}", response.body());
            assertEquals(404, get(app, "/actuator/health").statusCode());
            assertHealthOnly(app, "/manage");
            assertEquals(404, get(app, "/manage/env").statusCode());
            assertEquals(404, get(app, "/manage/configprops").statusCode());
        }
    }
}
