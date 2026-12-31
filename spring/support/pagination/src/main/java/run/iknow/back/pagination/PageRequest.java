package run.iknow.back.pagination;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** An offset or an exclusive key, never both. The offset fits JPA's setFirstResult. */
public record PageRequest<K>(int offset, int size, Optional<K> after) {
    public static final int MAX_SIZE = 100;

    public PageRequest {
        Objects.requireNonNull(after);
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE);
        }
        if (offset < 0 || (offset != 0 && after.isPresent())) {
            throw new IllegalArgumentException("offset must be nonnegative and zero with a cursor");
        }
    }

    public static <K> PageRequest<K> numbered(int page, int size) {
        long offset = (page - 1L) * size;
        if (page < 1 || offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("page must start at 1 and offset must fit an int");
        }
        return new PageRequest<>((int) offset, size, Optional.empty());
    }

    public static <K> PageRequest<K> after(K key, int size) {
        return new PageRequest<>(0, size, Optional.of(key));
    }

    public int fetchLimit() {
        return size + 1;
    }

    public <T> Slice<T> slice(List<T> rows) {
        if (rows.size() > fetchLimit()) {
            throw new IllegalArgumentException("query returned more than fetchLimit rows");
        }
        boolean more = rows.size() > size;
        return new Slice<>(more ? rows.subList(0, size) : rows, more);
    }
}
