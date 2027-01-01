package run.iknow.back.search;

import java.time.Instant;
import java.util.Optional;

/** An inclusive start and exclusive end at database microsecond precision. */
public record TimeRange(Optional<Instant> from, Optional<Instant> until) {
    public TimeRange {
        from.ifPresent(TimeRange::checkPrecision);
        until.ifPresent(TimeRange::checkPrecision);
        if (from.isPresent() && until.isPresent() && !from.orElseThrow().isBefore(until.orElseThrow())) {
            throw new IllegalArgumentException("Start must precede end");
        }
    }

    private static void checkPrecision(Instant value) {
        if (!value.equals(value.truncatedTo(java.time.temporal.ChronoUnit.MICROS))) {
            throw new IllegalArgumentException("Use microsecond precision or coarser");
        }
    }

    public static TimeRange all() {
        return new TimeRange(Optional.empty(), Optional.empty());
    }
}
