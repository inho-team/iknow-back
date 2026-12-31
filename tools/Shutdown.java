import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.security.MessageDigest;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Linux bootJar rehearsal. Own only a randomly named schema in a disposable database. */
class Shutdown {
    static String base;
    static final String token = UUID.randomUUID().toString();

    static int ready() throws InterruptedException {
        try {
            return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(base + "/ready"))
                    .timeout(Duration.ofSeconds(2)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException unavailable) {
            return -1;
        }
    }

    static String digest(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    interface Check { boolean ok() throws Exception; }
    static void await(String phase, int seconds, Check test) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!test.ok()) {
            if (System.nanoTime() > until) throw new AssertionError(phase);
            Thread.sleep(50);
        }
    }

    public static void main(String[] args) throws Exception {
        String url = System.getenv("IKNOW_TEST_PG_URL");
        if (!url.endsWith("_test")) throw new IllegalStateException("Requires isolated *_test database");
        String schema = "stop_" + UUID.randomUUID().toString().replace("-", "");
        String user = System.getenv("IKNOW_TEST_PG_USER");
        String password = System.getenv("IKNOW_TEST_PG_PASSWORD");
        try (var db = DriverManager.getConnection(url, user, password); var sql = db.createStatement()) {
            sql.execute("CREATE SCHEMA " + schema);
            try {
                sql.execute("SET search_path TO " + schema);
                int port;
                try (var socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
                base = "http://127.0.0.1:" + port;
                var builder = new ProcessBuilder("java", "-jar", args[0], "--server.port=" + port,
                        "--server.address=127.0.0.1", "--spring.sql.init.mode=always",
                        "--example.workflows.enabled=true", "--example.workflows.worker=true",
                        "--example.workflows.interval=100", "--example.shutdown.drain-ms=2000").inheritIO();
                builder.environment().put("SPRING_DATASOURCE_URL", url + "?currentSchema=" + schema + "&ApplicationName=" + schema);
                builder.environment().put("SPRING_DATASOURCE_USERNAME", user);
                builder.environment().put("SPRING_DATASOURCE_PASSWORD", password);
                var app = builder.start();
                try {
                    await("startup", 60, () -> {
                        if (!app.isAlive()) throw new AssertionError("early exit");
                        return ready() == 200;
                    });
                    sql.execute("INSERT INTO workflow_token VALUES ('" + digest(token) + "','alice',now()+interval '1 hour')");
                    sql.execute("INSERT INTO workflow_quota VALUES ('" + digest("notes:alice") + "',0,9223372036854775807)");
                    db.setAutoCommit(false);
                    sql.execute("SELECT * FROM workflow_quota FOR UPDATE");
                    sql.execute("LOCK workflow_report IN ACCESS EXCLUSIVE MODE");
                    try (var writer = DriverManager.getConnection(url, user, password); var seed = writer.createStatement()) {
                        seed.execute("INSERT INTO " + schema + ".workflow_item(id,owner_id,kind,request_key,original_value,current_value)"
                                + " VALUES ('n','alice','note','seed','title','title'),('j','alice','job','job','n','queued')");
                    }
                    var request = HttpRequest.newBuilder(URI.create(base + "/api/v1/notes"))
                            .header("Authorization", "Bearer " + token).header("Idempotency-Key", "shutdown")
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"title\":\"pending\"}")).build();
                    var pending = HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.discarding());
                    await("request and worker waiting on locks", 10, () -> {
                        sql.execute("SELECT pg_stat_clear_snapshot()");
                        try (var rows = sql.executeQuery("SELECT count(*) FROM pg_stat_activity WHERE application_name='"
                                + schema + "' AND wait_event_type='Lock'")) {
                            return rows.next() && rows.getInt(1) >= 2;
                        }
                    });
                    new ProcessBuilder("kill", "-TERM", Long.toString(app.pid())).start().waitFor();
                    await("refusing traffic", 3, () -> ready() == 503);
                    await("connector closed", 6, () -> ready() == -1);
                    db.commit();
                    db.setAutoCommit(true);
                    if (pending.get(10, TimeUnit.SECONDS).statusCode() != 201) throw new AssertionError("lost request");
                    if (!app.waitFor(25, TimeUnit.SECONDS) || (app.exitValue() != 143 && app.exitValue() != 0))
                        throw new AssertionError("unclean termination");
                    try (var rows = sql.executeQuery("SELECT current_value, (SELECT count(*) FROM workflow_report WHERE job_id='j') "
                            + "FROM workflow_item WHERE id='j'")) {
                        if (!rows.next() || !("succeeded".equals(rows.getString(1)) && rows.getInt(2) == 1
                                || "queued".equals(rows.getString(1)) && rows.getInt(2) == 0))
                            throw new AssertionError("partial worker commit");
                    }
                    System.out.println("SIGTERM passed: ready 200 -> 503 -> closed, request 201, consistent job, exit " + app.exitValue());
                } finally {
                    if (app.isAlive()) app.destroyForcibly().waitFor();
                }
            } finally {
                if (!db.getAutoCommit()) { db.rollback(); db.setAutoCommit(true); }
                sql.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
