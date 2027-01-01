package run.iknow.back.search;

import java.util.Locale;
import java.util.Objects;

/** The caller's enum is the complete allowlist. Map its constants to fixed database expressions. */
public record SortOrder<F extends Enum<F>>(F field, Direction direction) {
    public enum Direction {
        ASC,
        DESC
    }

    public SortOrder {
        Objects.requireNonNull(field);
        Objects.requireNonNull(direction);
    }

    public static <F extends Enum<F>> SortOrder<F> parse(Class<F> fields, String field, String direction) {
        try {
            return new SortOrder<>(
                    Enum.valueOf(fields, field.toUpperCase(Locale.ROOT)),
                    Direction.valueOf(direction.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Unknown search field or sort direction");
        }
    }

    public boolean descending() {
        return direction == Direction.DESC;
    }
}
