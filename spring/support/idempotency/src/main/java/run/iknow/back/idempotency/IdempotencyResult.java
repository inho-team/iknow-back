package run.iknow.back.idempotency;

import java.util.Objects;
import java.util.Optional;

/** A conflict never exposes the other request's result. */
public record IdempotencyResult(Status status, Optional<String> reference) {
    public enum Status {
        CREATED,
        REPLAYED,
        CONFLICT
    }

    public IdempotencyResult {
        Objects.requireNonNull(status);
        if ((status == Status.CONFLICT) != reference.isEmpty()
                || reference
                        .filter(value -> value.isBlank() || value.length() > 255)
                        .isPresent()) {
            throw new IllegalArgumentException(
                    "Expected a nonblank result reference of at most 255 characters only for successful requests");
        }
    }

    @Override
    public String toString() {
        return "IdempotencyResult[status=" + status + "]";
    }
}
