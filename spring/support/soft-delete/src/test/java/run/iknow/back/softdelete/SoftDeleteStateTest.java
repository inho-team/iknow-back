package run.iknow.back.softdelete;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import run.iknow.back.audit.AuditStamp;

class SoftDeleteStateTest {
    @Test
    void changesOnlyWhenStateAndTimePermit() {
        var initial = new AuditStamp("writer", Instant.EPOCH);
        var remove = new AuditStamp("owner", Instant.EPOCH.plusSeconds(1));
        var restore = new AuditStamp("admin", remove.at());
        var active = new SoftDeleteState(false, initial);
        assertTrue(active.restore(restore).isEmpty());
        var deleted = active.softDelete(remove).orElseThrow();
        assertEquals(new SoftDeleteState(true, remove), deleted);
        assertTrue(deleted.softDelete(restore).isEmpty());
        assertTrue(deleted.restore(initial).isEmpty());
        var restored = deleted.restore(restore).orElseThrow();
        assertEquals(new SoftDeleteState(false, restore), restored);
        assertTrue(restored.softDelete(initial).isEmpty());
    }
}
