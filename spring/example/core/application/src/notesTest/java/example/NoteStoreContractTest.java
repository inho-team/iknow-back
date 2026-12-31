package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.NoteStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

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
}
