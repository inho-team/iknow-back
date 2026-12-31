package run.iknow.back.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** An authenticated actor or named service and the time of one write. */
public record AuditStamp(String actor, Instant at) {
    public AuditStamp {
        Objects.requireNonNull(actor);
        if (actor.isBlank()
                || actor.length() > 128
                || !actor.equals(actor.strip())
                || actor.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(
                    "Expected a nonblank actor ID of at most 128 characters without surrounding whitespace or control characters");
        }
        at = at.truncatedTo(ChronoUnit.MICROS);
    }

    public static AuditStamp now(String actor, Clock clock) {
        return new AuditStamp(actor, clock.instant());
    }
}
