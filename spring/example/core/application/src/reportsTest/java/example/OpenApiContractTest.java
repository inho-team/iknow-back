package example;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class OpenApiContractTest {
    @Test
    void matchesLiveMappingsAndCommittedBytes() throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .run(
                        "--server.port=0",
                        "--server.address=127.0.0.1",
                        "--spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID(),
                        "--spring.sql.init.mode=always",
                        "--example.workflows.enabled=true")) {
            var mapping = app.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
            var expected = OpenApiContract.generate(mapping);
            assertEquals(expected, OpenApiContract.generate(mapping));
            var paths = tools.jackson.databind.json.JsonMapper.builder()
                    .build()
                    .readTree(expected)
                    .required("paths");
            var logout = paths.required("/api/v1/session").required("delete");
            assertEquals(Set.of("204"), logout.required("responses").propertyNames());
            assertTrue(
                    logout.required("security").values().stream().anyMatch(node -> node.isObject() && node.isEmpty()));
            for (String path : paths.propertyNames()) {
                for (var operation : paths.required(path)) {
                    assertEquals(
                            path.equals("/ready"),
                            operation.required("responses").has("503"),
                            path);
                }
            }
            var file = Path.of(System.getProperty("openapi.snapshot"));
            if (Boolean.getBoolean("openapi.write")) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, expected);
            }
            verify(expected, Files.readString(file));
            for (String key : List.of("/api/v1/session", "expiresIn", "428", "ETag")) {
                var changed = expected.replace("\"" + key + "\"", "\"removed\"");
                assertThrows(AssertionError.class, () -> verify(expected, changed), key);
            }
        }
    }

    private static void verify(String expected, String actual) {
        assertEquals(expected, actual, "OpenAPI drift: regenerate with -PwriteOpenApi=true and review the diff");
    }
}
