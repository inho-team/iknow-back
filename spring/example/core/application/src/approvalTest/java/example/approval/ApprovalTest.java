package example.approval;

import static org.junit.jupiter.api.Assertions.*;

import example.ExampleApplication;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

class ApprovalTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    private URI base;
    private tools.jackson.databind.JsonNode contract;

    private void verifyValue(tools.jackson.databind.JsonNode schema, tools.jackson.databind.JsonNode value) {
        if (schema.has("$ref")) {
            verifyValue(contract.at(schema.required("$ref").asString().substring(1)), value);
            return;
        }
        if (schema.has("enum")) assertTrue(schema.required("enum").valueStream().anyMatch(value::equals));
        if (!schema.has("type")) return;
        var type = schema.required("type");
        if (type.isArray() && value.isNull()) {
            assertTrue(type.valueStream().anyMatch(v -> v.asString().equals("null")));
            return;
        }
        switch (type.isArray() ? type.get(0).asString() : type.asString()) {
            case "integer" -> assertTrue(value.isIntegralNumber());
            case "string" -> assertTrue(value.isString());
            case "array" -> {
                assertTrue(value.isArray());
                for (var item : value) verifyValue(schema.required("items"), item);
            }
            case "object" -> {
                assertTrue(value.isObject());
                for (var field : schema.path("required")) assertTrue(value.has(field.asString()), field.asString());
                var props = schema.required("properties");
                for (String name : value.propertyNames()) verifyValue(props.required(name), value.required(name));
            }
            default -> fail(type.toString());
        }
    }

    private void verifyBody(int code, String path, String method, String body) throws Exception {
        if (code == 204 || (code == 200 && path.endsWith("/result"))) return;
        String route = "/api/v1/" + URI.create(path).getPath().replaceFirst("/[0-9a-f-]{36}", "/{id}");
        if (route.contains("/approval-members/")) route = "/api/v1/approval-members/{account}";
        if (route.contains("/approval-outbox/")) route = "/api/v1/approval-outbox/{id}/redrive";
        var responses = contract.required("paths")
                .required(route)
                .required(method.toLowerCase(Locale.ROOT))
                .required("responses");
        var schema = responses
                .required(code >= 400 ? "default" : String.valueOf(code))
                .required("content")
                .required(code >= 400 ? "application/problem+json" : "application/json")
                .required("schema");
        verifyValue(schema, mapper.readTree(body));
    }

    private static final String BODY =
            """
 {"title":"paper","category":"office","amountMinor":1200,"currency":"KRW"}
 """;
    private static final String PATH = "approval-requests";

    private HttpRequest request(String user, String method, String path, String body, String tag) {
        var builder = HttpRequest.newBuilder(base.resolve(path))
                .header("Authorization", "Bearer " + user.repeat(40))
                .header("X-Organization-Id", "team")
                .header("Idempotency-Key", tag == null ? "key" : tag)
                .header("Content-Type", "application/json");
        if (tag != null && tag.startsWith("\"")) builder.header("If-Match", tag);
        return builder.method(
                        method,
                        body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private String call(int code, String user, String method, String path, String body, String tag) throws Exception {
        var response = client.send(request(user, method, path, body, tag), HttpResponse.BodyHandlers.ofString());
        assertEquals(code, response.statusCode(), path + " " + response.body());
        verifyBody(code, path, method, response.body());
        return response.body();
    }

    private String id(String body) {
        return mapper.readTree(body).required("id").asString();
    }

    @Test
    void postgres() throws Exception {
        var root = Path.of(System.getProperty("approval.root"));
        contract = mapper.readTree(Files.readString(root.resolve("contract/approvals.json")));
        try (var pg = new PostgreSQLContainer("postgres:18")) {
            pg.start();
            pg.copyFileToContainer(MountableFile.forHostPath(root.resolve("migrations/approvals")), "/tmp/approvals");
            var result = pg.execInContainer(
                    "sh",
                    "-ec",
                    "cd /tmp/approvals;export PGUSER=$POSTGRES_USER PGDATABASE=$POSTGRES_DB PGPASSWORD=$POSTGRES_PASSWORD; sh apply.sh; sh apply.sh");
            assertEquals(0, result.getExitCode(), result.getStderr());
            try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                    .run(
                            "--server.port=0",
                            "--server.address=127.0.0.1",
                            "--spring.datasource.url=" + pg.getJdbcUrl(),
                            "--spring.datasource.username=" + pg.getUsername(),
                            "--spring.datasource.password=" + pg.getPassword(),
                            "--spring.sql.init.mode=always",
                            "--example.workflows.enabled=true",
                            "--example.approvals.enabled=true",
                            "--example.approvals.interval=600000",
                            "--iknow.problem-details.enabled=true")) {
                base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port")
                        + "/api/v1/");
                var db = app.getBean(JdbcTemplate.class);
                for (String user : List.of("r", "p", "a", "u", "x", "s")) {
                    db.update(
                            "INSERT INTO workflow_token VALUES(encode(sha256(convert_to(?,'UTF8')),'hex'),?,now()+interval '1 hour')",
                            user.repeat(40),
                            user);
                }
                db.update(
                        "INSERT INTO approval_member VALUES('team','r','REQUESTER'),('team','p','APPROVER'),('team','a','ADMIN'),('team','u','AUDITOR'),('team','s','REQUESTER')");
                call(200, "a", "GET", "approval-members", null, null);
                verifyMappings(app, root);
                call(403, "u", "PUT", "approval-members/x", "\"AUDITOR\"", null);
                call(204, "a", "PUT", "approval-members/x", "\"AUDITOR\"", null);
                call(204, "a", "DELETE", "approval-members/x", null, null);
                String first = call(201, "r", "POST", PATH, BODY, null);
                String path = PATH + "/" + id(first);
                assertEquals(id(first), id(call(201, "r", "POST", PATH, BODY, null)));
                call(409, "r", "POST", PATH, BODY.replace("paper", "pen"), null);
                call(403, "u", "POST", PATH, BODY, null);
                call(404, "x", "GET", path, null, null);
                call(404, "s", "GET", path, null, null);
                call(428, "r", "PATCH", path, BODY, null);
                call(200, "r", "PATCH", path, BODY, "\"1\"");
                call(412, "r", "PATCH", path, BODY, "\"1\"");
                String transitions = path + "/transitions";
                String submit = "{\"to\":\"SUBMITTED\"}";
                call(403, "u", "POST", transitions, submit, "\"2\"");
                call(200, "r", "POST", transitions, submit, "\"2\"");
                call(409, "r", "POST", transitions, submit, "\"3\"");
                var approve = request("p", "POST", transitions, "{\"to\":\"APPROVED\",\"comment\":\"ok\"}", "\"3\"");
                var left = client.sendAsync(approve, HttpResponse.BodyHandlers.ofString());
                var right = client.sendAsync(approve, HttpResponse.BodyHandlers.ofString());
                assertEquals(
                        Set.of(200, 412),
                        Set.of(left.join().statusCode(), right.join().statusCode()));
                call(200, "a", "POST", transitions, "{\"to\":\"PAID\"}", "\"4\"");
                call(403, "r", "GET", path + "/audit", null, null);
                assertEquals(
                        5,
                        mapper.readTree(call(200, "u", "GET", path + "/audit", null, null))
                                .required("items")
                                .size());
                assertThrows(
                        org.springframework.dao.DataAccessException.class,
                        () -> db.update("DELETE FROM approval_audit"));
                paging(first);
                locking(app.getBean(OutboxWorker.class), db);
                worker(app.getBean(OutboxWorker.class), db);
                matrix(path, db);
                concurrentPages();
            }
        }
    }

    private void verifyMappings(org.springframework.context.ApplicationContext app, Path root) throws Exception {
        var actual = new TreeSet<String>();
        var mappings = app.getBean(
                "requestMappingHandlerMapping",
                org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class);
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().equals(ApprovalController.class)) return;
            for (String path : mapping.getPatternValues())
                for (var verb : mapping.getMethodsCondition().getMethods()) actual.add(verb + " " + path);
        });
        var expected = new TreeSet<String>();
        var paths = mapper.readTree(Files.readString(root.resolve("contract/approvals.json")))
                .required("paths");
        for (String path : paths.propertyNames())
            for (String verb : paths.required(path).propertyNames())
                expected.add(verb.toUpperCase(Locale.ROOT) + " " + path);
        assertEquals(expected, actual);
    }

    private void matrix(String path, JdbcTemplate db) throws Exception {
        db.update("INSERT INTO approval_member VALUES('other','foreign','ADMIN')");
        String day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
        String period = "{\"from\":\"" + day + "\",\"to\":\"" + day + "\"}";
        String report = "settlement-reports";
        String job = report + "/" + id(call(202, "u", "POST", report, period, "auditor-report"));
        for (String user : List.of("r", "p", "a", "u")) {
            boolean admin = user.equals("a");
            boolean audit = admin || user.equals("u");
            call(200, user, "GET", PATH, null, null);
            call(200, user, "GET", path, null, null);
            call(audit ? 200 : 403, user, "GET", path + "/audit", null, null);
            call(audit ? 200 : 403, user, "GET", "audit-events", null, null);
            call(audit ? 202 : 403, user, "POST", report, period, "report-" + user);
            call(audit ? 200 : 403, user, "GET", job, null, null);
            call(audit ? 409 : 403, user, "GET", job + "/result", null, null);
            call(admin ? 404 : 403, user, "POST", "approval-outbox/9999999/redrive", null, null);
            call(admin ? 204 : 403, user, "PUT", "approval-members/example", "\"AUDITOR\"", null);
            call(admin ? 204 : 403, user, "DELETE", "approval-members/example", null, null);
            call(admin ? 200 : 403, user, "GET", "approval-members", null, null);
            call(user.equals("r") ? 201 : 403, user, "POST", PATH, BODY, "role-" + user);
            call(user.equals("r") ? 409 : 403, user, "PATCH", path, BODY, "\"5\"");
            for (String target : List.of("SUBMITTED", "CANCELLED", "APPROVED", "REJECTED", "PAID")) {
                String owner =
                        switch (target) {
                            case "SUBMITTED", "CANCELLED" -> "r";
                            case "PAID" -> "a";
                            default -> "p";
                        };
                call(
                        owner.equals(user) ? 409 : 403,
                        user,
                        "POST",
                        path + "/transitions",
                        "{\"to\":\"" + target + "\",\"comment\":\"ok\"}",
                        "\"5\"");
            }
        }
        call(404, "x", "GET", "approval-members", null, null);
        var actors = new TreeSet<String>();
        String cursor = "";
        do {
            var members = mapper.readTree(call(200, "a", "GET", "approval-members?limit=2" + cursor, null, null));
            for (var entry : members.required("items"))
                assertTrue(actors.add(entry.required("actor").asString()));
            var next = members.required("nextCursor");
            cursor = next.isNull() ? "" : "&cursor=" + next.asString();
        } while (!cursor.isEmpty());
        assertEquals(Set.of("a", "r", "p", "u", "s"), actors);
        call(400, "a", "GET", "approval-members?limit=101", null, null);
    }

    private void concurrentPages() throws Exception {
        for (String sort : List.of("amount", "-amount", "createdAt", "-createdAt")) {
            String query = PATH + "?sort=" + sort;
            var original =
                    mapper.readTree(call(200, "a", "GET", query, null, null)).required("items");
            var seen = new HashSet<String>();
            String cursor = "";
            do {
                var data = mapper.readTree(call(200, "a", "GET", query + "&limit=1" + cursor, null, null));
                for (var entry : data.required("items"))
                    assertTrue(seen.add(entry.required("id").asString()));
                if (cursor.isEmpty()) call(201, "r", "POST", PATH, BODY, "insert-" + sort);
                var next = data.required("nextCursor");
                cursor = next.isNull() ? "" : "&cursor=" + next.asString();
            } while (!cursor.isEmpty());
            for (var item : original)
                assertTrue(seen.contains(item.required("id").asString()), sort);
        }
    }

    void paging(String first) throws Exception {
        call(201, "r", "POST", PATH, BODY, "second");
        var page = mapper.readTree(call(200, "a", "GET", PATH + "?limit=1&sort=amount&category=office", null, null));
        String cursor = page.required("nextCursor").asString();
        var next = mapper.readTree(
                call(200, "a", "GET", PATH + "?limit=1&sort=amount&category=office&cursor=" + cursor, null, null));
        assertNotEquals(
                page.required("items").get(0).required("id"),
                next.required("items").get(0).required("id"));
        assertEquals(
                id(first),
                mapper.readTree(call(200, "u", "GET", PATH + "?status=PAID&minAmount=1200", null, null))
                        .required("items")
                        .get(0)
                        .required("id")
                        .asString());
    }

    private void locking(OutboxWorker worker, JdbcTemplate db) throws Exception {
        try (var connection = Objects.requireNonNull(db.getDataSource()).getConnection();
                var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute("SET LOCAL enable_seqscan=off");
            try (var plan = statement.executeQuery(
                    "EXPLAIN SELECT * FROM approval_outbox WHERE status='pending' ORDER BY next_attempt_at,id LIMIT 1")) {
                var lines = new StringBuilder();
                while (plan.next()) lines.append(plan.getString(1));
                assertTrue(lines.toString().contains("approval_due"), lines.toString());
            }
            try (var locked = statement.executeQuery(
                    "SELECT id FROM approval_outbox ORDER BY next_attempt_at,id LIMIT 1 FOR UPDATE")) {
                assertTrue(locked.next());
                long id = locked.getLong(1);
                worker.run();
                assertEquals(
                        "pending",
                        db.queryForObject("SELECT status FROM approval_outbox WHERE id=?", String.class, id));
                assertEquals(
                        1,
                        db.queryForObject("SELECT count(*) FROM approval_outbox WHERE status='done'", Integer.class));
            }
            connection.rollback();
        }
    }

    void worker(OutboxWorker worker, JdbcTemplate db) throws Exception {
        String report = "settlement-reports";
        String day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
        String period = "{\"from\":\"" + day + "\",\"to\":\"" + day + "\"}";
        String job = report + "/" + id(call(202, "a", "POST", report, period, null));
        db.update(
                "INSERT INTO approval_outbox(org_id,subject,event,attempts,next_attempt_at) VALUES('team',gen_random_uuid(),'POISON',4,now()-interval '1 day')");
        for (int i = 0; i < 10; i++) worker.run();
        assertEquals(1, worker.deadCount());
        call(403, "p", "GET", job + "/result", null, null);
        assertTrue(call(200, "u", "GET", job + "/result", null, null).contains("TOTAL,KRW,1200"));
        var dead = db.queryForObject("SELECT id FROM approval_outbox WHERE status='dead'", Long.class);
        call(204, "a", "POST", "approval-outbox/" + dead + "/redrive", null, null);
        worker.run();
        assertEquals(1, db.queryForObject("SELECT attempts FROM approval_outbox WHERE id=?", Integer.class, dead));
    }
}
