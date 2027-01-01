package run.iknow.back.idempotency;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import run.iknow.back.idempotency.IdempotencyResult.Status;

class IdempotencyTest {
    @Test
    void validatesScopeAndKeysWithoutLoggingThem() {
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyKey(" ", "create", "key"));
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyKey("a", "bad op", "key"));
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyKey("a", "create", "k".repeat(129)));
        var key = new IdempotencyKey("org:example", "notes.create", "secret_key");
        assertFalse(key.toString().contains("secret_key"));
        assertFalse(key.toString().contains("org:example"));
    }

    @Test
    void neverExposesResultsOnConflict() {
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyResult(Status.CONFLICT, Optional.of("42")));
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyResult(Status.REPLAYED, Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new IdempotencyResult(Status.CREATED, Optional.of(" ")));
        assertFalse(new IdempotencyResult(Status.CREATED, Optional.of("42"))
                .toString()
                .contains("42"));
    }
}
