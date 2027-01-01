package example;

import static org.junit.jupiter.api.Assertions.*;

import example.domain.Note;
import example.domain.NoteSearch;
import example.domain.NoteStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.search.SearchRequest;
import run.iknow.back.search.SortOrder;
import run.iknow.back.search.TimeRange;

class SearchContractTest extends WorkflowDatabaseTest {
    @Override
    void verify(String url, String user, String password) {
        try (var app = new SpringApplicationBuilder(ExampleApplication.class)
                .web(WebApplicationType.NONE)
                .properties(Map.of(
                        "spring.datasource.url",
                        url,
                        "spring.datasource.username",
                        user,
                        "spring.datasource.password",
                        password,
                        "spring.sql.init.mode",
                        "always"))
                .run()) {
            var store = app.getBean(NoteStore.class);
            var start = Instant.parse("2026-01-01T00:00:00.123456Z");
            var end = start.plusNanos(1000);
            var earlier = new AuditStamp("author", start.minusNanos(1000));
            var atStart = new AuditStamp("author", start);
            var atEnd = new AuditStamp("author", end);
            store.insert(new Note(1, "beta"), earlier);
            store.insert(new Note(2, "alpha"), atStart);
            store.insert(new Note(3, "alpha"), atStart);
            store.insert(new Note(4, "alpha"), atStart);
            store.insert(new Note(5, "alpha"), atEnd);
            store.insert(new Note(6, "beta"), atEnd);
            assertTrue(store.softDelete(3L, atEnd));
            verifyPages(store, "topic", "asc", List.of(2L, 4L, 5L, 1L, 6L));
            verifyPages(store, "topic", "desc", List.of(6L, 1L, 5L, 4L, 2L));
            verifyPages(store, "id", "asc", List.of(1L, 2L, 4L, 5L, 6L));
            verifyPages(store, "id", "desc", List.of(6L, 5L, 4L, 2L, 1L));
            var range = new TimeRange(Optional.of(start), Optional.of(end));
            var order = SortOrder.parse(NoteSearch.Field.class, "topic", "asc");
            var criteria = new NoteSearch(Optional.of("alpha"), range, order);
            assertEquals(
                    List.of(new Note(2, "alpha"), new Note(4, "alpha")),
                    store.search(SearchRequest.numbered(criteria, 1, 10)).items());
            var literal = new NoteSearch(Optional.of("%' OR 1=1"), TimeRange.all(), order);
            assertTrue(
                    store.search(SearchRequest.numbered(literal, 1, 2)).items().isEmpty());
            assertThrows(
                    IllegalArgumentException.class, () -> SortOrder.parse(NoteSearch.Field.class, "deleted", "asc"));
        }
    }

    private static void verifyPages(NoteStore store, String field, String direction, List<Long> expected) {
        var criteria = new NoteSearch(
                Optional.empty(), TimeRange.all(), SortOrder.parse(NoteSearch.Field.class, field, direction));
        var request = SearchRequest.<NoteSearch, Note>numbered(criteria, 1, 2);
        var ids = new ArrayList<Long>();
        for (int page = 1; page <= 3; page++) {
            var result = store.search(request);
            assertEquals(store.search(SearchRequest.numbered(criteria, page, 2)), result);
            result.items().forEach(row -> ids.add(row.id()));
            var cursor = request.nextCursor(result, note -> note);
            assertEquals(page < 3, cursor.isPresent());
            if (cursor.isPresent()) {
                request = SearchRequest.after(cursor.orElseThrow(), 2);
            }
        }
        assertEquals(expected, ids);
    }
}
