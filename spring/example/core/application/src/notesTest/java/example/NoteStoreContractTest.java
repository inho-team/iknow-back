package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.NoteStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

class NoteStoreContractTest {
    private ConfigurableApplicationContext app;
    private NoteStore store;

    @BeforeEach
    void openDatabase() {
        app = new SpringApplicationBuilder(ExampleApplication.class)
                .web(WebApplicationType.NONE)
                .run("--spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID());
        store = app.getBean(NoteStore.class);
    }

    @AfterEach
    void closeDatabase() {
        app.close();
    }

    @Test
    void findsStoredNotesById() {
        var saved = new Note(10, "editor's pick");
        store.save(saved);
        assertEquals(Optional.of(saved), store.findById(saved.id()));
        var audit = store.findAuditById(saved.id()).orElseThrow();
        assertEquals("system", audit.created().actor());
        assertEquals(audit.created(), audit.updated());
        assertEquals(Optional.empty(), store.findById(99));
    }

    @Test
    void findsExactTopicMatchesInIdOrder() {
        var first = new Note(10, "editor's pick");
        var second = new Note(30, first.topic());
        store.save(second);
        store.save(new Note(20, "other"));
        store.save(first);

        assertEquals(List.of(first, second), store.findByTopic(first.topic()));
        assertEquals(List.of(), store.findByTopic("%"));
    }

    @Test
    void rollsBackWritesWithTheCallingTransaction() {
        var pending = new Note(40, "pending");
        app.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
            store.save(pending);
            assertEquals(List.of(pending), store.findByTopic(pending.topic()));
            status.setRollbackOnly();
        });
        assertEquals(Optional.empty(), store.findById(pending.id()));
    }

    @Test
    void pagesByNumberAndExclusiveCursor() {
        var topic = "editor's % pick";
        var first = new Note(10, topic);
        var second = new Note(30, topic);
        var third = new Note(50, topic);
        var fourth = new Note(60, topic);
        List.of(fourth, second, new Note(20, "other"), first, third).forEach(store::save);

        var start = store.pageByTopic(topic, PageRequest.numbered(1, 2));
        assertEquals(new Slice<>(List.of(first, second), true), start);
        var cursor = start.nextCursor(Note::id).orElseThrow();
        assertEquals(second.id(), cursor);
        var last = store.pageByTopic(topic, PageRequest.after(cursor, 2));
        assertEquals(new Slice<>(List.of(third, fourth), false), last);
        assertEquals(last, store.pageByTopic(topic, PageRequest.numbered(2, 2)));
        assertTrue(last.nextCursor(Note::id).isEmpty());
        assertEquals(new Slice<>(List.of(), false), store.pageByTopic(topic, PageRequest.numbered(3, 2)));
        assertEquals(new Slice<>(List.of(fourth), false), store.pageByTopic(topic, PageRequest.after(55L, 2)));
        assertTrue(store.pageByTopic("%", PageRequest.numbered(1, 1)).items().isEmpty());
        store.save(new Note(15, topic));
        assertEquals(last, store.pageByTopic(topic, PageRequest.after(cursor, 2)));
    }

    @Test
    void preservesCreationAndRejectsOlderUpdates() {
        var original = new Note(8, "draft");
        var created = new AuditStamp("작성자", Instant.parse("2026-02-01T01:23:45.123456789Z"));
        var updated = new AuditStamp("editor's job", created.at().plusNanos(1000));
        var edited = new Note(8, "published");
        assertTrue(store.findAuditById(8).isEmpty());
        assertFalse(store.update(edited, updated));
        store.insert(original, created);
        var initial = AuditInfo.initial(created);
        assertEquals(Optional.of(initial), store.findAuditById(8));
        assertTrue(store.update(edited, updated));
        assertFalse(store.update(original, created));
        assertEquals(Optional.of(edited), store.findById(8));
        assertEquals(Optional.of(initial.modified(updated)), store.findAuditById(8));
    }

    @Test
    void rollsBackContentAndMetadataTogether() {
        var original = new Note(7, "original");
        var creator = new AuditStamp("writer", Instant.EPOCH);
        var edit = new AuditStamp("job", Instant.EPOCH.plusSeconds(1));
        store.insert(original, creator);
        app.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
            assertTrue(store.update(new Note(7, "pending"), edit));
            assertEquals(edit, store.findAuditById(7).orElseThrow().updated());
            status.setRollbackOnly();
        });
        assertEquals(Optional.of(original), store.findById(7));
        assertEquals(Optional.of(AuditInfo.initial(creator)), store.findAuditById(7));
    }

    @Test
    void rejectsStaleWritesAfterAnInterveningCommit() {
        var original = new Note(9, "original");
        var current = new Note(9, "committed");
        var creator = new AuditStamp("writer", Instant.EPOCH);
        var later = new AuditStamp("second", Instant.EPOCH.plusSeconds(2));
        store.insert(original, creator);
        var nested = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        app.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
            assertEquals(Optional.of(original), store.findById(9));
            nested.executeWithoutResult(inner -> assertTrue(store.update(current, later)));
            assertFalse(store.update(original, new AuditStamp("first", Instant.EPOCH.plusSeconds(1))));
        });
        assertEquals(Optional.of(current), store.findById(9));
        assertEquals(Optional.of(new AuditInfo(creator, later)), store.findAuditById(9));
    }
}
