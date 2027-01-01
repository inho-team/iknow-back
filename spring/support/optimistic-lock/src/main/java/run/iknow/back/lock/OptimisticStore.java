package run.iknow.back.lock;

import java.util.Optional;
import run.iknow.back.audit.AuditStamp;

/** New rows start at zero. Each successful write advances the version once. */
public interface OptimisticStore<ID, T> {
    Optional<Versioned<T>> findVersioned(ID id);

    /** Atomically check the version and write. Return false when no eligible row matched. */
    boolean updateIfVersion(T value, long expectedVersion, AuditStamp stamp);
}
