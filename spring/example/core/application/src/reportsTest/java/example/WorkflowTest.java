package example;

import static org.junit.jupiter.api.Assertions.*;

import example.reportjdbc.ReportWorker;
import example.shared.Quota;
import java.net.URI;
import java.net.http.*;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class WorkflowTest extends WorkflowDatabaseTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final String alice = UUID.randomUUID().toString();
    private final String bob = UUID.randomUUID().toString();
    private @Nullable URI base;

    private CompletableFuture<HttpResponse<String>> send(
            @Nullable String token, String method, String path, @Nullable String value, @Nullable String key) {
        var builder = HttpRequest.newBuilder(Objects.requireNonNull(base).resolve("/api/v1/" + path))
                .timeout(Duration.ofSeconds(10));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (key != null) builder.header(method.equals("PATCH") ? "If-Match" : "Idempotency-Key", key);
        if (value == null) builder.GET();
        else {
            var field = path.equals("report-jobs") ? "reportId" : "title";
            builder.header("Content-Type", "application/json")
                    .method(
                            method,
                            HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of(field, value))));
        }
        return client.sendAsync(builder.build(), BodyHandlers.ofString());
    }

    private void provision(JdbcTemplate db, String token, String owner) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        db.update(
                "INSERT INTO workflow_token(token_hash, owner_id, expires_at) VALUES (?,?,?)",
                HexFormat.of().formatHex(digest),
                owner,
                java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).plusHours(1));
    }

    String initialization() {
        return "always";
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
                        initialization()))
                .run(
                        "--spring.datasource.driver-class-name=example.CountingDriver",
                        "--server.port=0",
                        "--server.address=127.0.0.1",
                        "--example.workflows.enabled=true",
                        "--example.workflows.registration=true",
                        "--example.workflows.worker=true",
                        "--example.workflows.interval=200",
                        "--example.workflows.cleanup=true",
                        "--example.workflows.cleanup-delay=300")) {
            base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
            assertEquals(
                    200,
                    client.send(
                                    HttpRequest.newBuilder(
                                                    Objects.requireNonNull(base).resolve("/ready"))
                                            .timeout(Duration.ofSeconds(3))
                                            .build(),
                                    BodyHandlers.discarding())
                            .statusCode());
            var db = app.getBean(JdbcTemplate.class);
            if (url.startsWith("jdbc:postgresql:")) {
                verifyQuotaClock(db, app.getBean(TransactionTemplate.class), app.getBean(Quota.class));
            }
            assertEquals(401, send(null, "POST", "notes", "first", "k").join().statusCode());
            var anonymous = send(null, "GET", "organizations", null, null).join();
            assertEquals(401, anonymous.statusCode());
            assertEquals(
                    "Bearer", anonymous.headers().firstValue("WWW-Authenticate").orElseThrow());
            assertEquals(
                    "no-store", anonymous.headers().firstValue("Cache-Control").orElseThrow());
            assertTrue(anonymous.body().isEmpty());
            provision(db, alice, "alice");
            provision(db, bob, "bob");
            assertEquals(400, send(alice, "POST", "notes", "first", null).join().statusCode());
            var start = System.nanoTime();
            var creates = IntStream.range(0, 12)
                    .mapToObj(i -> send(alice, "POST", "notes", "first", "k"))
                    .toList();
            var first = creates.get(0).join();
            for (var pending : creates) {
                var result = pending.join();
                assertEquals(201, result.statusCode(), result.body());
                assertEquals(first.body(), result.body());
            }
            System.out.printf(
                    "workflow storage=%s 12 concurrent creates elapsed=%d ms%n",
                    System.getProperty("storage"),
                    Duration.ofNanos(System.nanoTime() - start).toMillis());
            assertEquals(1, db.queryForObject("SELECT count(*) FROM workflow_item", Integer.class));
            assertEquals(
                    409, send(alice, "POST", "notes", "changed", "k").join().statusCode());
            var id = mapper.readTree(first.body()).path("id").asString();
            var path = "notes/" + id;
            var tag = first.headers().firstValue("ETag").orElseThrow();
            assertEquals(404, send(bob, "GET", path, null, null).join().statusCode());
            assertEquals(404, send(bob, "PATCH", path, "other", tag).join().statusCode());
            assertEquals(201, send(bob, "POST", "notes", "other", "k").join().statusCode());
            assertEquals(428, send(alice, "PATCH", path, "edit", null).join().statusCode());
            var left = send(alice, "PATCH", path, "left", tag);
            var right = send(alice, "PATCH", path, "right", tag);
            assertEquals(
                    List.of(200, 412),
                    java.util.stream.Stream.of(left, right)
                            .map(p -> p.join().statusCode())
                            .sorted()
                            .toList());
            var winner = left.join().statusCode() == 200 ? left.join() : right.join();
            assertNotEquals(tag, winner.headers().firstValue("ETag").orElseThrow());
            assertEquals(
                    first.body(),
                    send(alice, "POST", "notes", "first", "k").join().body());
            CountingDriver.start();
            assertEquals(
                    winner.body(), send(alice, "GET", path, null, null).join().body());
            CountingDriver.budget("personal-get", 6);
            assertEquals(404, send(bob, "POST", "report-jobs", id, "k").join().statusCode());
            var job = send(alice, "POST", "report-jobs", id, "k");
            var replay = send(alice, "POST", "report-jobs", id, "k");
            assertEquals(202, job.join().statusCode());
            assertEquals(job.join().body(), replay.join().body());
            var jobPath = "report-jobs/"
                    + mapper.readTree(job.join().body()).path("id").asString();
            assertEquals(404, send(bob, "GET", jobPath, null, null).join().statusCode());
            assertEquals(200, send(alice, "GET", jobPath, null, null).join().statusCode());
            app.getBean(TransactionTemplate.class).executeWithoutResult(tx -> {
                db.update("DELETE FROM workflow_item WHERE owner_id='bob'");
                tx.setRollbackOnly();
            });
            assertEquals(3, db.queryForObject("SELECT count(*) FROM workflow_item", Integer.class));
            verifyAccounts(db, app.getBean(example.account.AccountRepository.class));
            if (url.startsWith("jdbc:postgresql:"))
                verifyRetryAfterLockWait(app.getBean(TransactionTemplate.class), db);
            db.update(
                    """
                    INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value)
                    VALUES ('orphan','other','job','missing',?,'queued')
                    """,
                    id);
            var worker = app.getBean(ReportWorker.class);
            var tasks = IntStream.range(0, 4)
                    .mapToObj(i -> CompletableFuture.runAsync(worker::run))
                    .toList();
            tasks.forEach(CompletableFuture::join);
            // The scheduled worker may own the row while all four callers skip the lock.
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while ("queued"
                    .equals(Objects.requireNonNull(db.queryForObject(
                            "SELECT current_value FROM workflow_item WHERE id='orphan'", String.class)))) {
                assertTrue(System.nanoTime() < deadline, "Scheduled worker did not finish orphan job");
                Thread.sleep(25);
            }
            assertEquals(
                    "failed",
                    Objects.requireNonNull(db.queryForObject(
                            "SELECT current_value FROM workflow_item WHERE id='orphan'", String.class)));
            assertEquals(2, db.queryForObject("SELECT count(*) FROM workflow_report", Integer.class));
            CountingDriver.start();
            assertEquals(
                    200,
                    send(
                                    alice,
                                    "PATCH",
                                    path,
                                    "last",
                                    winner.headers().firstValue("ETag").orElseThrow())
                            .join()
                            .statusCode());
            CountingDriver.budget("personal-patch", 6);
            limitsAndCleanup(db, id);
            app.getBean(TransactionTemplate.class).executeWithoutResult(tx -> {
                for (int i = 0; i < 100; i++) {
                    db.update(
                            """
                            INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value,completed_at)
                            VALUES (?,'budget','job',?,'source','failed',?)
                            """,
                            "batch" + i,
                            "key" + i,
                            java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC)
                                    .minusDays(60));
                }
                CountingDriver.cleanup(() -> example.jdbc.CleanupProbe.run(app));
                assertEquals(
                        0,
                        db.queryForObject("SELECT count(*) FROM workflow_item WHERE owner_id='budget'", Integer.class));
            });
            db.update("UPDATE workflow_token SET expires_at = CURRENT_TIMESTAMP");
            assertEquals(401, send(alice, "GET", path, null, null).join().statusCode());
        }
    }

    private tools.jackson.databind.JsonNode call(
            int code,
            String method,
            String path,
            @Nullable String token,
            @Nullable String org,
            @Nullable Map<String, String> fields)
            throws Exception {
        var req = HttpRequest.newBuilder(Objects.requireNonNull(base).resolve("/api/v1/" + path))
                .timeout(Duration.ofSeconds(15));
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (org != null) req.header("X-Organization-Id", org);
        if (fields == null) req.method(method, HttpRequest.BodyPublishers.noBody());
        else
            req.header("Content-Type", "application/json")
                    .header("Idempotency-Key", "op")
                    .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(fields)));
        var response = client.send(req.build(), BodyHandlers.ofString());
        assertEquals(code, response.statusCode(), method + " " + path);
        var body = mapper.readTree(response.body().isBlank() ? "{}" : response.body());
        if (code < 300 && !response.body().isBlank()) OpenApiContract.verifyResponse(method, path, code, body);
        return body;
    }

    private void verifyQuotaClock(JdbcTemplate db, TransactionTemplate tx, Quota quota) {
        tx.executeWithoutResult(status -> {
            // Start the transaction earlier than the quota operation, as when a row lock blocks it.
            db.execute("SELECT pg_sleep(0.025)");
            long before = Objects.requireNonNull(
                            db.queryForObject("SELECT statement_timestamp()", java.time.OffsetDateTime.class))
                    .toInstant()
                    .toEpochMilli();
            quota.take("test-clock", "probe", 1, 60);
            long until = Objects.requireNonNull(db.queryForObject("SELECT until_ms FROM workflow_quota", Long.class));
            assertTrue(until >= before + 60_000, "The quota window predates the operation");
            status.setRollbackOnly();
        });
    }

    private void verifyConcurrentLogins(String admin) throws Exception {
        var credentials =
                Map.of("username", "missing", "password", UUID.randomUUID().toString());
        var request = HttpRequest.newBuilder(Objects.requireNonNull(base).resolve("/api/v1/session"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(credentials)))
                .build();
        var logins = IntStream.range(0, 12)
                .mapToObj(i -> client.sendAsync(request, BodyHandlers.discarding()))
                .toList();
        call(200, "GET", "organizations", admin, null, null);
        int failures = 0;
        for (var login : logins) {
            var response = login.join();
            if (response.statusCode() == 401) {
                failures++;
            } else {
                assertEquals(429, response.statusCode());
                long seconds =
                        response.headers().firstValueAsLong("Retry-After").orElseThrow();
                assertTrue(seconds > 0 && seconds <= 60, "Unexpected login Retry-After: " + seconds);
            }
        }
        assertEquals(5, failures);
    }

    private void verifyRetryAfterLockWait(TransactionTemplate tx, JdbcTemplate db) {
        var bucket = example.jdbc.Digests.digest("login-failure:waiting");
        // A committed placeholder must survive scheduled cleanup until SELECT FOR UPDATE.
        // The lock holder sets the actual 60-second deadline from the database clock below.
        db.update("INSERT INTO workflow_quota(bucket,hits,until_ms) VALUES (?,0,?)", bucket, Long.MAX_VALUE);
        var request = HttpRequest.newBuilder(Objects.requireNonNull(base).resolve("/api/v1/session"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of(
                        "username", "waiting", "password", UUID.randomUUID().toString()))))
                .build();
        var pending = tx.execute(status -> {
            db.queryForObject("SELECT hits FROM workflow_quota WHERE bucket=? FOR UPDATE", Integer.class, bucket);
            var login = client.sendAsync(request, BodyHandlers.discarding());
            var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (Objects.requireNonNull(db.queryForObject(
                            """
                    SELECT count(*) FROM pg_stat_activity
                    WHERE wait_event_type='Lock' AND pg_backend_pid() = ANY(pg_blocking_pids(pid))
                    """,
                            Integer.class))
                    == 0) {
                assertTrue(System.nanoTime() < end, "login did not wait for the quota lock");
            }
            db.execute("SELECT pg_sleep(1.5)");
            db.update(
                    """
                    UPDATE workflow_quota SET hits=5,
                        until_ms=(extract(epoch FROM clock_timestamp()) * 1000)::bigint + 60000 WHERE bucket=?
                    """,
                    bucket);
            return login;
        });
        var response = pending.join();
        assertEquals(429, response.statusCode());
        long seconds = response.headers().firstValueAsLong("Retry-After").orElseThrow();
        assertTrue(seconds > 0 && seconds <= 60, "Retry-After " + seconds);
    }

    private void verifyAccounts(JdbcTemplate db, example.account.AccountRepository accounts) throws Exception {
        var credentials =
                Map.of("username", "member1", "password", UUID.randomUUID().toString());
        var other = Map.of("username", "member2", "password", UUID.randomUUID().toString());
        call(400, "POST", "accounts", null, null, Map.of("username", "member1", "password", "short"));
        call(201, "POST", "accounts", null, null, credentials);
        call(409, "POST", "accounts", null, null, credentials);
        call(201, "POST", "accounts", null, null, other);
        var query = "SELECT password_hash FROM workflow_account WHERE username='member1'";
        var initial = Objects.requireNonNull(db.queryForObject(query, String.class));
        assertTrue(initial.matches("pbkdf2-sha256[$]600000[$][0-9a-f]{96}"));
        assertTrue(initial.length() <= 255);
        var legacy = Objects.requireNonNull(
                org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()
                        .encode(credentials.get("password")));
        db.update("UPDATE workflow_account SET password_hash=? WHERE username='member1'", legacy);
        call(401, "POST", "session", null, null, Map.of("username", "member1", "password", other.get("password")));
        assertEquals(legacy, Objects.requireNonNull(db.queryForObject(query, String.class)));
        CountingDriver.start();
        var admin = call(200, "POST", "session", null, null, credentials)
                .path("token")
                .asString();
        CountingDriver.budget("login", 9);
        var upgraded = accounts.find(new example.account.Username("member1")).orElseThrow();
        assertTrue(upgraded.passwordHash().startsWith("pbkdf2-sha256$600000$"));
        assertFalse(accounts.upgrade(upgraded.id(), legacy, initial));
        assertEquals(upgraded.passwordHash(), Objects.requireNonNull(db.queryForObject(query, String.class)));
        var reader =
                call(200, "POST", "session", null, null, other).path("token").asString();
        verifyConcurrentLogins(admin);
        var org = call(201, "POST", "organizations", admin, null, Map.of("name", "Team"))
                .path("id")
                .asString();
        assertEquals(
                "admin",
                call(200, "GET", "organizations", admin, null, null)
                        .get(0)
                        .path("role")
                        .asString());
        db.update("INSERT INTO workflow_member SELECT id,admin_id,'viewer' FROM workflow_org WHERE id=?", org);
        var both = call(200, "GET", "organizations", admin, null, null);
        assertEquals(1, both.size());
        assertEquals("admin", both.get(0).path("role").asString());
        db.update("DELETE FROM workflow_member WHERE org_id=?", org);
        var title = Map.of("title", "shared");
        var note = call(201, "POST", "notes", admin, org, title).path("id").asString();
        call(404, "GET", "notes/" + note, admin, null, null);
        call(403, "GET", "notes/" + note, reader, org, null);
        var member = "organizations/" + org + "/members/member2";
        call(204, "PUT", member, admin, null, Map.of("role", "viewer"));
        CountingDriver.start();
        call(200, "GET", "notes/" + note, reader, org, null);
        CountingDriver.budget("org-get", 6);
        call(403, "POST", "report-jobs", reader, org, Map.of("reportId", note));
        call(403, "PUT", member, reader, null, Map.of("role", "editor"));
        call(204, "PUT", member, admin, null, Map.of("role", "editor"));
        CountingDriver.start();
        var job = call(202, "POST", "report-jobs", reader, org, Map.of("reportId", note))
                .path("id")
                .asString();
        CountingDriver.budget("submit", 11);
        var path = "report-jobs/" + job;
        var end = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!"succeeded"
                .equals(call(200, "GET", path, admin, org, null).path("status").asString())) {
            assertTrue(System.nanoTime() < end, "worker did not finish");
            Thread.sleep(100);
        }
        CountingDriver.start();
        var report = call(200, "GET", path + "/result", reader, org, null);
        CountingDriver.budget("result", 6);
        assertEquals("shared", report.path("title").asString());
        assertEquals(note, report.path("noteId").asString());
        call(204, "DELETE", member, admin, null, null);
        call(403, "GET", path + "/result", reader, org, null);
        for (int i = 0; i < 5; i++) {
            call(401, "POST", "session", null, null, Map.of("username", "member1", "password", other.get("password")));
        }
        call(429, "POST", "session", null, null, credentials);
        call(200, "POST", "session", null, null, other);
        call(400, "POST", "accounts", null, null, Map.of());
        call(429, "POST", "accounts", null, null, Map.of());
        call(204, "DELETE", "session", admin, null, null);
        call(401, "GET", "notes/" + note, admin, org, null);
    }

    private void limitsAndCleanup(JdbcTemplate db, String id) throws Exception {
        for (int i = 0; i < 3; i++)
            assertEquals(202, send(alice, "POST", "report-jobs", id, "k").join().statusCode());
        var denied = send(alice, "POST", "report-jobs", id, "k").join();
        assertEquals(429, denied.statusCode());
        assertTrue(Integer.parseInt(denied.headers().firstValue("Retry-After").orElseThrow()) > 0);
        db.update("UPDATE workflow_quota SET until_ms=0");
        assertEquals(202, send(alice, "POST", "report-jobs", id, "k").join().statusCode());
        int accepted = 0;
        for (int batch = 0; batch < 8; batch++) {
            var pending = IntStream.range(0, 8)
                    .mapToObj(i -> send(alice, "POST", "notes", "first", "k"))
                    .toList();
            for (var request : pending) {
                var result = request.join();
                if (result.statusCode() == 201) accepted++;
                else assertEquals(429, result.statusCode());
            }
        }
        assertEquals(60, accepted);
        assertEquals(201, send(bob, "POST", "notes", "other", "k").join().statusCode());
        var old = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).minusDays(31);
        db.update(
                """
                INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value,completed_at,retention_hold)
                VALUES ('held','bob','job','protected','x','failed',?,true),
                       ('unknown','bob','job','unknown','x','failed',NULL,false)
                """,
                old);
        db.update("INSERT INTO workflow_token VALUES ('old','other',?)", old);
        db.update("UPDATE workflow_item SET completed_at=? WHERE kind='job' AND owner_id IN ('alice','other')", old);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (Objects.requireNonNull(db.queryForObject(
                        "SELECT count(*) FROM workflow_item WHERE kind='job' AND owner_id IN ('alice','other')",
                        Integer.class))
                > 0) {
            assertTrue(System.nanoTime() < end, "cleanup did not run");
            Thread.sleep(100);
        }
        assertEquals(
                2,
                db.queryForObject("SELECT count(*) FROM workflow_item WHERE id IN ('held','unknown')", Integer.class));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM workflow_report", Integer.class));
        assertEquals(0, db.queryForObject("SELECT count(*) FROM workflow_token WHERE token_hash='old'", Integer.class));
        assertEquals(200, send(alice, "GET", "notes/" + id, null, null).join().statusCode());
        assertEquals(3, db.queryForObject("SELECT count(*) FROM workflow_item WHERE kind='note'", Integer.class));
    }
}
