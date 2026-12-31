package run.iknow.back.audit;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class AuditInfoTest {
    @Test
    void usesAnInjectedClockAndDatabasePrecision() {
        var clock = Clock.fixed(Instant.parse("2026-01-02T00:00:00.123456789Z"), ZoneId.of("Asia/Seoul"));
        var stamp = AuditStamp.now("worker", clock);
        assertEquals(Instant.parse("2026-01-02T00:00:00.123456Z"), stamp.at());
        var initial = AuditInfo.initial(stamp);
        assertEquals(stamp, initial.updated());
        var editor = new AuditStamp("editor", stamp.at().plusSeconds(5));
        var result = initial.modified(editor);
        assertEquals(stamp, result.created());
        assertEquals(editor, result.updated());
        assertThrows(IllegalArgumentException.class, () -> result.modified(stamp));
        assertThrows(IllegalArgumentException.class, () -> new AuditInfo(editor, stamp));
    }

    @Test
    void rejectsInvalidActors() {
        for (String actor : new String[] {"", " ", " padded", "a\nb", "x".repeat(129)}) {
            assertThrows(IllegalArgumentException.class, () -> new AuditStamp(actor, Instant.EPOCH));
        }
        assertEquals(128, new AuditStamp("a".repeat(128), Instant.EPOCH).actor().length());
    }
}
