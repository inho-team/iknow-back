package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.NoteStore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

class SoftDeleteContractTest extends WorkflowDatabaseTest {
    @Override
    void verify(String url, String user, String password) {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .web(WebApplicationType.NONE)
                .properties(Map.of(
                        "spring.datasource.url", url,
                        "spring.datasource.username", user,
                        "spring.datasource.password", password,
                        "spring.sql.init.mode", "always"))
                .run()) {
            var store = app.getBean(NoteStore.class);
            var transactions = app.getBean(TransactionTemplate.class);
            verifyVisibility(store);
            verifyRollback(store, transactions);
            verifyConcurrentDelete(store, transactions, app.getBean(PlatformTransactionManager.class));
        }
    }

    private static void verifyVisibility(NoteStore store) {
        var created = new AuditStamp("writer", Instant.EPOCH);
        var removed = new AuditStamp("owner", Instant.EPOCH.plusSeconds(2));
        var restored = new AuditStamp("admin", Instant.EPOCH.plusSeconds(3));
        var first = new Note(1, "shared");
        var middle = new Note(2, "shared");
        var last = new Note(3, "shared");
        assertFalse(store.softDelete(2L, removed));
        assertFalse(store.restore(2L, restored));
        assertTrue(store.findDeletionById(2L).isEmpty());
        List.of(first, middle, last).forEach(note -> store.insert(note, created));
        assertFalse(store.restore(2L, restored));
        assertFalse(store.softDelete(2L, new AuditStamp("old", Instant.EPOCH.minusSeconds(1))));
        assertTrue(store.softDelete(2L, removed));
        assertTrue(store.findById(2).isEmpty());
        assertTrue(store.findAuditById(2).isEmpty());
        assertEquals(List.of(first, last), store.findByTopic("shared"));
        var page = new Slice<>(List.of(last), false);
        assertEquals(page, store.pageByTopic("shared", PageRequest.numbered(2, 1)));
        assertEquals(page, store.pageByTopic("shared", PageRequest.after(1L, 1)));
        assertFalse(store.update(new Note(2, "changed"), restored));
        assertFalse(store.softDelete(2L, restored));
        assertFalse(store.restore(2L, created));
        assertEquals(Optional.of(removed), store.findDeletionById(2L));
        assertTrue(store.restore(2L, restored));
        assertFalse(store.restore(2L, restored));
        assertFalse(store.softDelete(2L, removed));
        assertTrue(store.findDeletionById(2L).isEmpty());
        assertEquals(Optional.of(middle), store.findById(2));
        assertEquals(Optional.of(new AuditInfo(created, restored)), store.findAuditById(2));
        assertEquals(List.of(first, middle, last), store.findByTopic("shared"));
        assertTrue(store.update(new Note(2, "changed"), restored));
    }

    private static void verifyRollback(NoteStore store, TransactionTemplate transactions) {
        var note = new Note(5, "draft");
        var created = new AuditStamp("author", Instant.EPOCH);
        var removed = new AuditStamp("owner", Instant.EPOCH);
        store.insert(note, created);
        transactions.executeWithoutResult(status -> {
            assertTrue(store.softDelete(5L, removed));
            assertTrue(store.findById(5).isEmpty());
            status.setRollbackOnly();
        });
        assertEquals(Optional.of(AuditInfo.initial(created)), store.findAuditById(5));
        assertTrue(store.softDelete(5L, removed));
        transactions.executeWithoutResult(status -> {
            assertTrue(store.restore(5L, created));
            assertEquals(Optional.of(note), store.findById(5));
            status.setRollbackOnly();
        });
        assertEquals(Optional.of(removed), store.findDeletionById(5L));
    }

    private static void verifyConcurrentDelete(
            NoteStore store, TransactionTemplate transactions, PlatformTransactionManager manager) {
        var note = new Note(4, "draft");
        var removed = new AuditStamp("owner", Instant.EPOCH.plusSeconds(1));
        store.insert(note, new AuditStamp("author", Instant.EPOCH));
        var nested = new TransactionTemplate(manager);
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transactions.executeWithoutResult(status -> {
            assertEquals(Optional.of(note), store.findById(4));
            nested.executeWithoutResult(inner -> assertTrue(store.softDelete(4L, removed)));
            assertTrue(store.findById(4).isEmpty());
            assertEquals(Optional.of(removed), store.findDeletionById(4L));
            assertFalse(store.update(new Note(4, "changed"), removed));
        });
    }
}
