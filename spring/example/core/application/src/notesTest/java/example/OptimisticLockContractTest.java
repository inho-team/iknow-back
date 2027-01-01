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
import org.springframework.transaction.support.TransactionTemplate;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.lock.Versioned;

class OptimisticLockContractTest extends WorkflowDatabaseTest {
    private static final AuditStamp CREATED = new AuditStamp("author", Instant.EPOCH);
    private static final AuditStamp EDITED = new AuditStamp("editor", Instant.EPOCH);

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
            var store = app.getBean(NoteStore.class);
            verifyLifecycle(store);
            verifyLegacyWritesAndRollback(store, app.getBean(TransactionTemplate.class));
            verifyConcurrentWriters(store);
        }
    }

    private static void verifyLifecycle(NoteStore store) {
        var original = new Note(1, "draft");
        var edited = new Note(1, "published");
        assertTrue(store.findVersioned(1L).isEmpty());
        assertFalse(store.updateIfVersion(edited, 0, EDITED));
        store.insert(original, CREATED);
        var initial = store.findVersioned(1L).orElseThrow();
        assertEquals(new Versioned<>(original, 0), initial);
        assertFalse(store.updateIfVersion(edited, -1, EDITED));
        assertFalse(store.updateIfVersion(edited, 0, new AuditStamp("old", Instant.EPOCH.minusSeconds(1))));
        assertTrue(store.updateIfVersion(edited, initial.version(), EDITED));
        assertFalse(store.updateIfVersion(original, 0, CREATED));
        assertFalse(store.softDeleteIfVersion(1L, 0, CREATED));
        assertFalse(store.restoreIfVersion(1L, 1, CREATED));
        assertEquals(Optional.of(initial.next(edited)), store.findVersioned(1L));
        assertEquals(Optional.of(new AuditInfo(CREATED, EDITED)), store.findAuditById(1));
        assertTrue(store.softDeleteIfVersion(1L, 1, CREATED));
        assertTrue(store.findVersioned(1L).isEmpty());
        assertFalse(store.softDeleteIfVersion(1L, 2, EDITED));
        assertFalse(store.updateIfVersion(original, 2, EDITED));
        assertFalse(store.restoreIfVersion(1L, 1, EDITED));
        var deletion = store.findVersionedDeletion(1L).orElseThrow();
        assertEquals(new Versioned<>(CREATED, 2), deletion);
        assertTrue(store.restoreIfVersion(1L, deletion.version(), EDITED));
        assertTrue(store.findVersionedDeletion(1L).isEmpty());
        assertFalse(store.updateIfVersion(original, 1, CREATED));
        assertEquals(Optional.of(new Versioned<>(edited, 3)), store.findVersioned(1L));
        assertEquals(Optional.of(new AuditInfo(CREATED, EDITED)), store.findAuditById(1));
    }

    private static void verifyLegacyWritesAndRollback(NoteStore store, TransactionTemplate transactions) {
        var note = new Note(2, "draft");
        store.insert(note, CREATED);
        assertTrue(store.update(note, CREATED));
        assertFalse(store.updateIfVersion(note, 0, EDITED));
        assertTrue(store.softDelete(2L, CREATED));
        assertFalse(store.restoreIfVersion(2L, 1, EDITED));
        assertTrue(store.restore(2L, CREATED));
        var current = new Versioned<>(note, 3);
        assertEquals(Optional.of(current), store.findVersioned(2L));
        transactions.executeWithoutResult(status -> {
            assertTrue(store.updateIfVersion(new Note(2, "pending"), 3, EDITED));
            assertTrue(store.softDeleteIfVersion(2L, 4, EDITED));
            assertEquals(Optional.of(new Versioned<>(EDITED, 5)), store.findVersionedDeletion(2L));
            status.setRollbackOnly();
        });
        assertEquals(Optional.of(current), store.findVersioned(2L));
        assertEquals(Optional.of(AuditInfo.initial(CREATED)), store.findAuditById(2));
    }

    private static void verifyConcurrentWriters(NoteStore store) throws Exception {
        store.insert(new Note(3, "draft"), CREATED);
        var first = new Note(3, "A");
        var second = new Note(3, "B");
        var barrier = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> compete(store, first, barrier));
            var b = workers.submit(() -> compete(store, second, barrier));
            boolean won = a.get(15, TimeUnit.SECONDS);
            assertNotEquals(won, b.get(15, TimeUnit.SECONDS));
            var winner = won ? first : second;
            assertEquals(Optional.of(new Versioned<>(winner, 1)), store.findVersioned(3L));
            assertEquals(
                    winner.topic(),
                    store.findAuditById(3).orElseThrow().updated().actor());
        } finally {
            workers.shutdownNow();
        }
    }

    private static boolean compete(NoteStore store, Note note, CyclicBarrier barrier) throws Exception {
        var snapshot = store.findVersioned(note.id()).orElseThrow();
        barrier.await(10, TimeUnit.SECONDS);
        return store.updateIfVersion(note, snapshot.version(), new AuditStamp(note.topic(), Instant.EPOCH));
    }
}
