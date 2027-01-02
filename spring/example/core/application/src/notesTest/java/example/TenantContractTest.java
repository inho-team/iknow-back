package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.TenantNoteStore.Query;
import example.domain.TenantNoteStore.Row;
import example.domain.TenantNoteStore.Writer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import run.iknow.back.idempotency.IdempotencyResult.Status;
import run.iknow.back.tenant.TenantScope;

class TenantContractTest extends WorkflowDatabaseTest {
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
            var service = app.getBean(TenantNotes.class);
            var first = UUID.randomUUID();
            var permitted = new AtomicBoolean(true);
            var a = new TenantScope(first, "alice", (actor, id, access) -> permitted.get());
            var b = new TenantScope(UUID.randomUUID(), "alice", (actor, id, access) -> true);
            var one = new Note(1, "first");
            var two = new Note(1, "second");
            assertEquals(Status.CREATED, service.create(a, "same", one).status());
            assertTrue(service.find(b, 1).isEmpty());
            assertFalse(service.edit(b, two, 0));
            assertFalse(service.delete(b, 1, 0));
            assertEquals(Status.CREATED, service.create(b, "same", two).status());
            assertEquals(Status.REPLAYED, service.create(a, "same", one).status());
            assertEquals(Status.REPLAYED, service.create(b, "same", two).status());
            assertEquals(Status.CONFLICT, service.create(a, "same", two).status());
            verifyChanges(service, a, b);
            verifyPermissions(service, first, one);
            verifyRollback(service, b, app.getBean(TransactionTemplate.class));
            verifyPages(service, a, b);
            var query = new Query(a);
            var writer = new Writer(a);
            permitted.set(false);
            assertThrows(SecurityException.class, query::getTenant);
            assertThrows(SecurityException.class, writer::getTenant);
            assertThrows(SecurityException.class, () -> service.create(a, "same", one));
            assertThrows(SecurityException.class, () -> service.find(a, 1));
            assertThrows(SecurityException.class, () -> service.list(a, 0, 1));
        }
    }

    private static void verifyPages(TenantNotes service, TenantScope a, TenantScope b) {
        assertEquals(
                Status.CREATED,
                service.create(b, "only-b", new Note(3, "hidden")).status());
        assertEquals(
                Status.CREATED, service.create(a, "only-a", new Note(4, "last")).status());
        assertEquals(List.of(new Row(2, "separate", 0)), service.list(a, 1, 1));
        assertEquals(List.of(new Row(4, "last", 0)), service.list(a, 2, 1));
        assertEquals(List.of(new Row(3, "hidden", 0)), service.list(b, 2, 100));
        assertTrue(service.find(a, 3).isEmpty());
        assertFalse(service.delete(a, 3, 0));
        assertThrows(IllegalArgumentException.class, () -> service.list(a, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> service.list(a, 0, 101));
    }

    private static void verifyChanges(TenantNotes service, TenantScope a, TenantScope b) {
        assertTrue(service.edit(a, new Note(1, "edited"), 0));
        assertFalse(service.edit(a, new Note(1, "stale"), 0));
        assertTrue(service.delete(a, 1, 1));
        assertTrue(service.find(a, 1).isEmpty());
        assertTrue(service.list(a, 0, 10).isEmpty());
        assertFalse(service.restore(b, 1, 2));
        assertTrue(service.restore(a, 1, 2));
        assertEquals(List.of(new Row(1, "edited", 3)), service.list(a, 0, 10));
        assertEquals(new Row(1, "second", 0), service.find(b, 1).orElseThrow());
        assertEquals(List.of(new Row(1, "second", 0)), service.list(b, 0, 10));
        assertTrue(service.list(b, 1, 10).isEmpty());
    }

    private static void verifyPermissions(TenantNotes service, UUID id, Note note) {
        var reader = new TenantScope(id, "alice", (actor, org, access) -> access == TenantScope.Access.READ);
        assertTrue(service.find(reader, 1).isPresent());
        assertThrows(SecurityException.class, () -> service.create(reader, "same", note));
        assertThrows(SecurityException.class, () -> service.edit(reader, note, 3));
        assertThrows(SecurityException.class, () -> service.delete(reader, 1, 3));
        assertThrows(SecurityException.class, () -> service.restore(reader, 1, 3));
        var other = new TenantScope(id, "bob", (actor, org, access) -> true);
        assertEquals(
                Status.CREATED,
                service.create(other, "same", new Note(2, "separate")).status());
    }

    private static void verifyRollback(TenantNotes service, TenantScope scope, TransactionTemplate tx) {
        var note = new Note(2, "retry");
        tx.executeWithoutResult(status -> {
            assertEquals(Status.CREATED, service.create(scope, "rollback", note).status());
            status.setRollbackOnly();
        });
        assertTrue(service.find(scope, 2).isEmpty());
        assertEquals(Status.CREATED, service.create(scope, "rollback", note).status());
    }
}
