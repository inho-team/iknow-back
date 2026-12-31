package example;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** MVC supplies the routes. Map responses and conditional status codes need explicit wire metadata. */
final class OpenApiContract {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();
    private static final Map<String, String> TEXT = Map.of("type", "string");
    private static final Map<String, Object> POSITIVE = Map.of("type", "integer", "minimum", 1);
    private static final Map<String, String> TAG = Map.of("type", "string", "pattern", "^\"[1-9][0-9]{0,17}\"$");
    private static final Pattern VARIABLE = Pattern.compile("\\{([^}]+)}");

    private static Map<String, Object> model(Map<String, ?> fields) {
        return Map.of("type", "object", "properties", fields, "required", new TreeSet<>(fields.keySet()));
    }

    private static Map<String, Object> schemas() {
        var models = new TreeMap<String, Object>();
        var title = Map.of("type", "string", "minLength", 1, "maxLength", 255);
        models.put("Health", model(Map.of("status", Map.of("type", "string", "enum", List.of("ok")))));
        models.put("Unavailable", model(Map.of("status", Map.of("type", "string", "enum", List.of("unavailable")))));
        models.put(
                "SessionResponse",
                model(Map.of(
                        "token", Map.of("type", "string", "pattern", "^[a-zA-Z0-9_-]{43}$"), "expiresIn", POSITIVE)));
        models.put(
                "Credentials",
                model(Map.of(
                        "username",
                        Map.of("type", "string", "pattern", "^[a-z0-9_-]{3,64}$"),
                        "password",
                        Map.of("type", "string", "minLength", 12, "maxLength", 256))));
        models.put("NoteInput", model(Map.of("title", title)));
        models.put("Note", model(Map.of("id", TEXT, "title", title)));
        models.put("ReportInput", model(Map.of("reportId", title)));
        models.put("Id", model(Map.of("id", TEXT)));
        models.put(
                "Job",
                model(Map.of(
                        "id",
                        TEXT,
                        "status",
                        Map.of("type", "string", "enum", List.of("queued", "succeeded", "failed")))));
        models.put(
                "Report",
                model(Map.of(
                        "noteId",
                        TEXT,
                        "title",
                        title,
                        "revision",
                        POSITIVE,
                        "generatedAt",
                        Map.of("type", "string", "format", "date-time"))));
        var name = Map.of("type", "string", "minLength", 1, "maxLength", 100);
        models.put("TeamInput", model(Map.of("name", name)));
        models.put("MemberInput", model(Map.of("role", Map.of("type", "string", "enum", List.of("editor", "viewer")))));
        models.put(
                "Organization",
                model(Map.of(
                        "id",
                        Map.of("type", "string", "format", "uuid"),
                        "name",
                        name,
                        "role",
                        Map.of("type", "string", "enum", List.of("admin", "editor", "viewer")))));
        var error = Map.of(
                "type",
                "object",
                "required",
                List.of("field", "code"),
                "properties",
                Map.of("field", TEXT, "code", TEXT, "message", TEXT));
        models.put(
                "Problem",
                Map.of(
                        "type",
                        "object",
                        "required",
                        List.of("code", "status", "title"),
                        "properties",
                        Map.of(
                                "type",
                                TEXT,
                                "title",
                                TEXT,
                                "status",
                                Map.of("type", "integer"),
                                "detail",
                                TEXT,
                                "instance",
                                TEXT,
                                "code",
                                TEXT,
                                "requestId",
                                TEXT,
                                "errors",
                                Map.of("type", "array", "items", error))));
        return models;
    }

    private record Endpoint(
            @Nullable String input, int status, @Nullable String output, java.util.List<Integer> errors) {
        Endpoint(@Nullable String input, int status, @Nullable String output, Integer... errors) {
            this(input, status, output, java.util.List.of(errors));
        }
    }

    private static final Map<String, Endpoint> ENDPOINTS = Map.ofEntries(
            Map.entry("GET /health", new Endpoint(null, 200, "Health")),
            Map.entry("GET /ready", new Endpoint(null, 200, "Health", 503)),
            Map.entry("POST /api/v1/accounts", new Endpoint("Credentials", 201, null, 400, 404, 409)),
            Map.entry("POST /api/v1/session", new Endpoint("Credentials", 200, "SessionResponse", 400, 401)),
            Map.entry("DELETE /api/v1/session", new Endpoint(null, 204, null)),
            Map.entry("POST /api/v1/organizations", new Endpoint("TeamInput", 201, "Id", 400, 401, 403)),
            Map.entry("GET /api/v1/organizations", new Endpoint(null, 200, "Organization", 401)),
            Map.entry(
                    "PUT /api/v1/organizations/{org}/members/{name}",
                    new Endpoint("MemberInput", 204, null, 400, 401, 403, 404, 409)),
            Map.entry(
                    "DELETE /api/v1/organizations/{org}/members/{name}",
                    new Endpoint(null, 204, null, 401, 403, 404, 409)),
            Map.entry("POST /api/v1/notes", new Endpoint("NoteInput", 201, "Note", 400, 401, 403, 409)),
            Map.entry("GET /api/v1/notes/{id}", new Endpoint(null, 200, "Note", 401, 403, 404)),
            Map.entry("PATCH /api/v1/notes/{id}", new Endpoint("NoteInput", 200, "Note", 400, 401, 403, 404, 412, 428)),
            Map.entry("POST /api/v1/report-jobs", new Endpoint("ReportInput", 202, "Id", 400, 401, 403, 404, 409)),
            Map.entry("GET /api/v1/report-jobs/{id}", new Endpoint(null, 200, "Job", 401, 403, 404)),
            Map.entry("GET /api/v1/report-jobs/{id}/result", new Endpoint(null, 200, "Report", 401, 403, 404)));

    private static Object content(String name) {
        Object schema = Map.of("$ref", "#/components/schemas/" + name);
        if ("Organization".equals(name)) schema = Map.of("type", "array", "items", schema);
        return Map.of(
                "Problem".equals(name) ? "application/problem+json" : "application/json", Map.of("schema", schema));
    }

    private static Object response(int status, @Nullable String name) {
        var headers = new TreeMap<String, Object>();
        headers.put("X-Request-Id", Map.of("schema", TEXT));
        if ("Note".equals(name)) headers.put("ETag", Map.of("required", true, "schema", TAG));
        if (status == 401)
            headers.put("WWW-Authenticate", Map.of("schema", Map.of("type", "string", "const", "Bearer")));
        if (status == 429 || status == 503) headers.put("Retry-After", Map.of("schema", POSITIVE));
        var response = new TreeMap<String, Object>();
        response.put("description", HttpStatus.valueOf(status).getReasonPhrase());
        response.put("headers", headers);
        if (name != null) response.put("content", content(name));
        return response;
    }

    private static Object operation(String route, Endpoint endpoint) {
        var operation = new TreeMap<String, Object>();
        var responses = new TreeMap<String, Object>();
        responses.put(String.valueOf(endpoint.status), response(endpoint.status, endpoint.output));
        for (int status : endpoint.errors) {
            responses.put(
                    String.valueOf(status), response(status, route.equals("GET /ready") ? "Unavailable" : "Problem"));
        }
        var bearer = Map.of("bearer", List.of());
        if (route.equals("DELETE /api/v1/session")) {
            operation.put("security", List.of(Map.of(), bearer));
        } else if (route.contains("/api/v1/")) {
            responses.put("429", response(429, "Problem"));
            if (!"Credentials".equals(endpoint.input)) operation.put("security", List.of(bearer));
        }
        operation.put("responses", responses);
        if (endpoint.input != null)
            operation.put("requestBody", Map.of("required", true, "content", content(endpoint.input)));
        var params = new ArrayList<Object>();
        var matcher = VARIABLE.matcher(route);
        while (matcher.find())
            params.add(Map.of("name", matcher.group(1), "in", "path", "required", true, "schema", TEXT));
        if (route.contains("/notes") || route.contains("/report-jobs")) {
            params.add(Map.of(
                    "name", "X-Organization-Id", "in", "header", "schema", Map.of("type", "string", "format", "uuid")));
            if (route.startsWith("POST "))
                params.add(Map.of(
                        "name",
                        "Idempotency-Key",
                        "in",
                        "header",
                        "required",
                        true,
                        "schema",
                        Map.of("type", "string", "pattern", "^[a-zA-Z0-9_-]{1,128}$")));
            if (route.startsWith("PATCH "))
                params.add(Map.of("name", "If-Match", "in", "header", "required", true, "schema", TAG));
        }
        if (!params.isEmpty()) operation.put("parameters", params);
        return operation;
    }

    static String generate(RequestMappingHandlerMapping mappings) {
        var paths = new TreeMap<String, Map<String, Object>>();
        var routes = new TreeSet<String>();
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("example")) return;
            for (String path : mapping.getPatternValues()) {
                for (var method : mapping.getMethodsCondition().getMethods()) {
                    var route = method + " " + path;
                    var endpoint = ENDPOINTS.get(route);
                    assertNotNull(endpoint, route);
                    assertTrue(routes.add(route), route);
                    paths.computeIfAbsent(path, ignored -> new TreeMap<>())
                            .put(method.name().toLowerCase(Locale.ROOT), operation(route, endpoint));
                }
            }
        });
        assertEquals(ENDPOINTS.keySet(), routes);
        var components = Map.of(
                "schemas", schemas(), "securitySchemes", Map.of("bearer", Map.of("type", "http", "scheme", "bearer")));
        var spec = Map.of(
                "openapi",
                "3.1.0",
                "info",
                Map.of("title", "iKnow Spring API", "version", "1.0.0"),
                "paths",
                paths,
                "components",
                components);
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(spec).replace("\r\n", "\n") + "\n";
    }

    static void verifyResponse(String method, String path, int code, JsonNode body) {
        var route = method + " /api/v1/" + path;
        var endpoint = ENDPOINTS.entrySet().stream()
                .filter(entry -> route.matches(VARIABLE.matcher(entry.getKey()).replaceAll("[^/]+")))
                .findFirst()
                .orElseThrow()
                .getValue();
        assertEquals(endpoint.status, code);
        JsonNode schema = JSON.valueToTree(schemas().get(endpoint.output));
        if ("Organization".equals(endpoint.output)) {
            assertTrue(body.isArray());
            for (var item : body) verifyFields(schema, item);
        } else verifyFields(schema, body);
    }

    private static void verifyFields(JsonNode schema, JsonNode body) {
        assertEquals(schema.required("properties").propertyNames(), body.propertyNames());
        for (String key : body.propertyNames()) {
            var value = body.required(key);
            var field = schema.required("properties").required(key);
            if ("integer".equals(field.required("type").asString())) {
                assertTrue(
                        value.isIntegralNumber()
                                && value.asLong() >= field.required("minimum").asLong(),
                        key);
            } else {
                assertTrue(value.isString(), key);
                if (field.has("pattern"))
                    assertTrue(
                            value.asString().matches(field.required("pattern").asString()), key);
                if (field.has("enum"))
                    assertTrue(field.required("enum").values().contains(value), key);
            }
        }
    }
}
