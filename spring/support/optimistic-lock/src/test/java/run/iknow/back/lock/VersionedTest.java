package run.iknow.back.lock;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class VersionedTest {
    @Test
    void advancesWithoutMutatingTheOriginalOrWrapping() {
        var original = new Versioned<>("first", 0);
        assertEquals(new Versioned<>("second", 1), original.next("second"));
        assertEquals(0, original.version());
        assertThrows(IllegalArgumentException.class, () -> new Versioned<>("first", -1));
        var last = new Versioned<>("last", Long.MAX_VALUE);
        assertThrows(ArithmeticException.class, () -> last.next("overflow"));
    }
}
