package run.iknow.back.tenant;

import java.util.Objects;
import java.util.UUID;

/** Request-local identity. Supply a trusted principal and server-side membership lookup. */
public final class TenantScope {
    public enum Access {
        READ,
        WRITE
    }

    @FunctionalInterface
    public interface Membership {
        boolean allowed(String actor, UUID tenant, Access access);
    }

    private final UUID tenant;
    private final String actor;
    private final Membership membership;

    public TenantScope(UUID tenant, String actor, Membership membership) {
        this.tenant = Objects.requireNonNull(tenant);
        if (actor.isBlank()
                || actor.length() > 128
                || !actor.equals(actor.strip())
                || actor.chars().anyMatch(Character::isISOControl)
                || !actor.codePoints().allMatch(c -> c < 0xd800 || c > 0xdfff)) {
            throw new IllegalArgumentException("Expected a valid actor of 1 to 128 characters");
        }
        this.actor = actor;
        this.membership = Objects.requireNonNull(membership);
    }

    public String actor() {
        return actor;
    }

    /** Recheck access on every operation, including retries. */
    public String require(Access access) {
        if (!membership.allowed(actor, tenant, Objects.requireNonNull(access))) {
            throw new SecurityException("Tenant access denied");
        }
        return tenant.toString();
    }

    @Override
    public String toString() {
        return "TenantScope[redacted]";
    }
}
