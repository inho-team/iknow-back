package run.iknow.back.tenant;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import run.iknow.back.tenant.TenantScope.Access;

class TenantScopeTest {
    @Test
    void checksTheCurrentGrant() {
        var id = UUID.randomUUID();
        var active = new AtomicBoolean(true);
        var scope = new TenantScope(
                id,
                "reader",
                (user, org, grant) -> active.get() && id.equals(org) && user.equals("reader") && grant == Access.READ);
        assertEquals(id.toString(), scope.require(Access.READ));
        assertEquals("reader", scope.actor());
        assertThrows(SecurityException.class, () -> scope.require(Access.WRITE));
        active.set(false);
        assertThrows(SecurityException.class, () -> scope.require(Access.READ));
        assertEquals("TenantScope[redacted]", scope.toString());
    }

    @Test
    void rejectsInvalidActors() {
        for (String actor : new String[] {"", " alice", "a\nb", "x".repeat(129), "\ud800"}) {
            assertThrows(
                    IllegalArgumentException.class, () -> new TenantScope(UUID.randomUUID(), actor, (u, t, a) -> true));
        }
    }
}
