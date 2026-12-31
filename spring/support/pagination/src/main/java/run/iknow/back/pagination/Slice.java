package run.iknow.back.pagination;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public record Slice<T>(List<T> items, boolean hasNext) {
    public Slice {
        items = List.copyOf(items);
        if (hasNext && items.isEmpty()) {
            throw new IllegalArgumentException("a slice with a next page must contain an item");
        }
    }

    public <K> Optional<K> nextCursor(Function<? super T, ? extends K> key) {
        return hasNext ? Optional.of(key.apply(items.get(items.size() - 1))) : Optional.empty();
    }
}
