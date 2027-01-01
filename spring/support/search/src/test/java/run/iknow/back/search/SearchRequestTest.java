package run.iknow.back.search;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

class SearchRequestTest {
    private enum Field {
        ID,
        TOPIC
    }

    @Test
    void acceptsOnlyDeclaredFieldsAndDirections() {
        assertTrue(SortOrder.parse(Field.class, "topic", "desc").descending());
        assertThrows(IllegalArgumentException.class, () -> SortOrder.parse(Field.class, "topic, id", "asc"));
        assertThrows(IllegalArgumentException.class, () -> SortOrder.parse(Field.class, "id", "desc nulls first"));
        var now = Optional.of(Instant.EPOCH);
        assertThrows(IllegalArgumentException.class, () -> new TimeRange(now, now));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimeRange(Optional.of(Instant.EPOCH.plusNanos(1)), Optional.empty()));
    }

    @Test
    void bindsTheCursorToTheOriginalSearch() {
        var request = SearchRequest.<String, Integer>numbered("original", 1, 2);
        var cursor =
                request.nextCursor(new Slice<>(List.of(3, 5), true), n -> n).orElseThrow();
        assertEquals(Optional.of(5), SearchRequest.after(cursor, 1).afterKey());
        assertThrows(
                IllegalArgumentException.class, () -> new SearchRequest<>("changed", PageRequest.after(cursor, 2)));
        assertTrue(request.nextCursor(new Slice<>(List.of(8), false), n -> n).isEmpty());
    }
}
