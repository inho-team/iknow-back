package example;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FeatureSelectionTest extends WorkflowDatabaseTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    private @org.jspecify.annotations.Nullable URI base;
    private @org.jspecify.annotations.Nullable String token;

    private boolean enabled(String feature) {
        return Arrays.asList(System.getProperty("workflowFeatures").split(",")).contains(feature);
    }

    private JsonNode call(
            int status,
            String path,
            @org.jspecify.annotations.Nullable Map<String, String> body,
            @org.jspecify.annotations.Nullable String org)
            throws Exception {
        var request = HttpRequest.newBuilder(
                        java.util.Objects.requireNonNull(base).resolve(path))
                .timeout(Duration.ofSeconds(10));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (org != null) request.header("X-Organization-Id", org);
        if (body != null)
            request.header("Content-Type", "application/json")
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        var result = client.send(request.build(), BodyHandlers.ofString());
        assertEquals(status, result.statusCode(), path);
        return mapper.readTree(result.body().isBlank() ? "{}" : result.body());
    }

    private String provision(JdbcTemplate db, String user, OffsetDateTime expiry) throws Exception {
        var value = UUID.randomUUID().toString();
        var hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        db.update(
                "INSERT INTO workflow_token(token_hash,owner_id,expires_at) VALUES (?,?,?)",
                HexFormat.of().formatHex(hash),
                user,
                expiry);
        return value;
    }

    @Override
    void verify(String url, String user, String password) throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .properties(Map.of(
                        "spring.datasource.url",
                        url,
                        "spring.datasource.username",
                        user,
                        "spring.datasource.password",
                        password,
                        "spring.sql.init.mode",
                        "always"))
                .run(
                        "--server.port=0",
                        "--server.address=127.0.0.1",
                        "--example.workflows.enabled=true",
                        "--example.workflows.registration=true",
                        "--example.workflows.worker=true",
                        "--example.workflows.interval=100")) {
            base = URI.create(
                    "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port") + "/api/v1/");
            var db = app.getBean(JdbcTemplate.class);
            var credentials =
                    Map.of("username", "writer", "password", UUID.randomUUID().toString());
            call(enabled("account") ? 201 : 404, "accounts", credentials, null);
            var login = call(enabled("account") ? 200 : 404, "session", credentials, null);
            call(enabled("organization") ? 401 : 404, "organizations", null, null);
            call(enabled("note") ? 401 : 404, "notes/one", null, null);
            call(enabled("report") ? 401 : 404, "report-jobs/one", null, null);

            String owner;
            if (enabled("account")) {
                token = login.path("token").asString();
                owner = db.queryForObject("SELECT id FROM workflow_account WHERE username='writer'", String.class);
            } else {
                owner = UUID.randomUUID().toString();
                if (enabled("organization")) {
                    db.update(
                            "INSERT INTO workflow_account(id,username,password_hash) VALUES (?,'writer','disabled')",
                            owner);
                }
                token = provision(
                        db, owner, OffsetDateTime.now(java.time.ZoneOffset.UTC).minusMinutes(1));
                call(enabled("note") ? 401 : 404, "notes/one", null, null);
                call(enabled("report") ? 401 : 404, "report-jobs/one", null, null);
                call(enabled("organization") ? 401 : 404, "organizations", null, null);
                token = provision(
                        db, owner, OffsetDateTime.now(java.time.ZoneOffset.UTC).plusHours(1));
            }
            var org = call(enabled("organization") ? 201 : 404, "organizations", Map.of("name", "Team"), null);
            String orgId = enabled("organization")
                    ? org.path("id").asString()
                    : UUID.randomUUID().toString();
            var note = call(enabled("note") ? 201 : 404, "notes", Map.of("title", "one"), null);
            var id = enabled("note")
                    ? note.path("id").asString()
                    : UUID.randomUUID().toString();
            if (enabled("note")) {
                assertEquals(
                        "one",
                        call(200, "notes/" + id, null, null).path("title").asString());
                call(enabled("organization") ? 201 : 403, "notes", Map.of("title", "team"), orgId);
            } else if (enabled("report")) {
                db.update(
                        """
                        INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value)
                        VALUES (?,?,'note','seed','one','one')
                        """,
                        id,
                        owner);
            }
            var input = Map.of("reportId", id);
            var job = call(enabled("report") ? 202 : 404, "report-jobs", input, null);
            if (enabled("report")) {
                call(enabled("organization") ? 404 : 403, "report-jobs", input, orgId);
                var path = "report-jobs/" + job.path("id").asString();
                long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
                while (!"succeeded"
                        .equals(call(200, path, null, null).path("status").asString())) {
                    assertTrue(System.nanoTime() < deadline, "Report worker did not finish");
                    Thread.sleep(100);
                }
                assertEquals(
                        id,
                        call(200, path + "/result", null, null).path("noteId").asString());
                token = provision(
                        db,
                        "other",
                        OffsetDateTime.now(java.time.ZoneOffset.UTC).plusHours(1));
                call(404, "report-jobs", input, null);
                call(404, path + "/result", null, null);
            }
        }
    }
}
