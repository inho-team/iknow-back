package run.iknow.back.lock;

import java.util.Objects;

/** A value and its nonnegative version read in the same statement. */
public record Versioned<T>(T value, long version) {
    public Versioned {
        Objects.requireNonNull(value);
        if (version < 0) {
            throw new IllegalArgumentException("Version must be nonnegative");
        }
    }

    /** Expected snapshot after one successful write, never a substitute for the database check. */
    public Versioned<T> next(T replacement) {
        return new Versioned<>(replacement, Math.incrementExact(version));
    }
}
