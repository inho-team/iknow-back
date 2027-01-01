package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.NoteStore;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.idempotency.IdempotencyKey;
import run.iknow.back.idempotency.IdempotencyResult;
import run.iknow.back.idempotency.IdempotencyResult.Status;
import run.iknow.back.idempotency.JdbcIdempotency;

class IdempotencyContractTest extends WorkflowDatabaseTest {
    private static final AuditStamp AUTHOR = new AuditStamp("author", Instant.EPOCH);

    @Override
    void verify(String url, String user, String password) throws Exception {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .web(WebApplicationType.NONE)
                .properties(Map.of(
                        "spring.datasource.url", url,
                        "spring.datasource.username", user,
                        "spring.datasource.password", password,
                        "spring.sql.init.mode", "always"))
                .run()) {
            var service = app.getBean(IdempotentNotes.class);
            var store = app.getBean(NoteStore.class);
            verifyReplay(service, store);
            verifyRetry(service, store, app.getBean(TransactionTemplate.class));
            var db = app.getBean(JdbcTemplate.class);
            verifyScope(db, app.getBean(TransactionTemplate.class));
            verifyRace(service, db, "race", 5, 5);
            verifyRace(service, db, "conflict", 6, 7);
        }
    }

    private static void verifyReplay(IdempotentNotes service, NoteStore store) {
        var note = new Note(1, "처음");
        var result = service.create("same", note, AUTHOR);
        assertEquals(new IdempotencyResult(Status.CREATED, Optional.of("1")), result);
        var later = new AuditStamp("author", AUTHOR.at().plusSeconds(1));
        assertTrue(store.updateIfVersion(new Note(1, "edited"), 0, later));
        assertEquals(new IdempotencyResult(Status.REPLAYED, result.reference()), service.create("same", note, later));
        assertEquals(
                new IdempotencyResult(Status.CONFLICT, Optional.empty()),
                service.create("same", new Note(1, "changed"), later));
        assertEquals("edited", store.findById(1).orElseThrow().topic());
        assertEquals(
                Status.CREATED,
                service.create("same", new Note(2, "처음"), new AuditStamp("other", Instant.EPOCH))
                        .status());
        assertTrue(store.softDelete(1L, later));
        assertEquals(Status.REPLAYED, service.create("same", note, AUTHOR).status());
        assertTrue(store.findById(1).isEmpty());
    }

    private static void verifyRetry(IdempotentNotes service, NoteStore store, TransactionTemplate tx) {
        var note = new Note(3, "retry");
        tx.executeWithoutResult(status -> {
            assertEquals(Status.CREATED, service.create("retry", note, AUTHOR).status());
            status.setRollbackOnly();
        });
        assertTrue(store.findById(3).isEmpty());
        assertEquals(Status.CREATED, service.create("retry", note, AUTHOR).status());
        assertThrows(RuntimeException.class, () -> service.create("failure", note, AUTHOR));
        assertEquals(
                Status.CREATED,
                service.create("failure", new Note(4, "corrected"), AUTHOR).status());
    }

    private static void verifyScope(JdbcTemplate db, TransactionTemplate tx) {
        var other = new IdempotencyKey("author", "note.export.v1", "same");
        ConnectionCallback<IdempotencyResult> export =
                connection -> JdbcIdempotency.execute(connection, other, new byte[] {1}, () -> "export");
        assertThrows(IllegalStateException.class, () -> db.execute(export));
        assertEquals(
                new IdempotencyResult(Status.CREATED, Optional.of("export")), tx.execute(status -> db.execute(export)));
        assertEquals(
                new IdempotencyResult(Status.REPLAYED, Optional.of("export")),
                tx.execute(status -> db.execute(export)));
    }

    private static void verifyRace(IdempotentNotes service, JdbcTemplate db, String key, long left, long right)
            throws Exception {
        var start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> compete(service, start, key, left));
            var b = workers.submit(() -> compete(service, start, key, right));
            var first = a.get(15, TimeUnit.SECONDS);
            var second = b.get(15, TimeUnit.SECONDS);
            boolean leftWon = first.status() == Status.CREATED;
            var winner = leftWon ? first : second;
            var other = leftWon ? second : first;
            assertEquals(Status.CREATED, winner.status());
            assertEquals(Optional.of(Long.toString(leftWon ? left : right)), winner.reference());
            if (left == right) {
                assertEquals(new IdempotencyResult(Status.REPLAYED, winner.reference()), other);
            } else {
                assertEquals(new IdempotencyResult(Status.CONFLICT, Optional.empty()), other);
            }
            assertEquals(
                    1,
                    db.queryForObject(
                            "SELECT COUNT(*) FROM example_note WHERE id IN (?,?)", Integer.class, left, right));
            assertEquals(
                    1,
                    db.queryForObject(
                            "SELECT COUNT(*) FROM iknow_idempotency WHERE request_key=?", Integer.class, key));
        } finally {
            workers.shutdownNow();
        }
    }

    private static IdempotencyResult compete(IdempotentNotes service, CyclicBarrier start, String key, long id)
            throws Exception {
        start.await(10, TimeUnit.SECONDS);
        return service.create(key, new Note(id, "once"), AUTHOR);
    }
}
