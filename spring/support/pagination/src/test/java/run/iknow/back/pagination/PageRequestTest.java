package run.iknow.back.pagination;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PageRequestTest {
    @Test
    void boundsDatabaseRequests() {
        assertEquals(0, PageRequest.numbered(1, 100).offset());
        assertEquals(100, PageRequest.numbered(2, 100).offset());
        assertEquals(101, PageRequest.after(1L, 100).fetchLimit());
        assertThrows(IllegalArgumentException.class, () -> PageRequest.numbered(0, 1));
        assertThrows(IllegalArgumentException.class, () -> PageRequest.numbered(1, 0));
        assertThrows(IllegalArgumentException.class, () -> PageRequest.after(1L, 101));
        assertThrows(IllegalArgumentException.class, () -> PageRequest.numbered(Integer.MAX_VALUE, 2));
        assertThrows(IllegalArgumentException.class, () -> new PageRequest<>(1, 2, Optional.of(3)));
    }

    @Test
    void copiesVisibleRowsAndUsesLastVisibleKey() {
        var request = PageRequest.numbered(1, 2);
        var rows = new ArrayList<>(List.of("a", "bb", "ccc"));
        var slice = request.slice(rows);
        rows.clear();
        assertEquals(List.of("a", "bb"), slice.items());
        assertEquals(Optional.of(2), slice.nextCursor(String::length));
        assertThrows(UnsupportedOperationException.class, () -> slice.items().clear());
        assertThrows(IllegalArgumentException.class, () -> request.slice(List.of(1, 2, 3, 4)));
        assertFalse(request.slice(List.of(1, 2)).hasNext());
        assertTrue(request.slice(List.<String>of()).nextCursor(String::length).isEmpty());
    }
}
