package run.iknow.back.search;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

/** Q contains immutable filters and ordering. K includes a unique tie breaker. */
public record SearchRequest<Q, K>(Q criteria, PageRequest<Cursor<Q, K>> page) {
    public record Cursor<Q, K>(Q criteria, K key) {
        public Cursor {
            Objects.requireNonNull(criteria);
            Objects.requireNonNull(key);
        }
    }

    public SearchRequest {
        Objects.requireNonNull(criteria);
        if (page.after().isPresent()
                && !criteria.equals(page.after().orElseThrow().criteria())) {
            throw new IllegalArgumentException("Search conditions changed; restart from the first page");
        }
    }

    public static <Q, K> SearchRequest<Q, K> numbered(Q criteria, int page, int size) {
        return new SearchRequest<>(criteria, PageRequest.numbered(page, size));
    }

    public static <Q, K> SearchRequest<Q, K> after(Cursor<Q, K> cursor, int size) {
        return new SearchRequest<>(cursor.criteria(), PageRequest.after(cursor, size));
    }

    public Optional<K> afterKey() {
        return page.after().map(Cursor::key);
    }

    public <T> Optional<Cursor<Q, K>> nextCursor(Slice<T> slice, Function<? super T, ? extends K> key) {
        return slice.nextCursor(row -> new Cursor<>(criteria, key.apply(row)));
    }
}
