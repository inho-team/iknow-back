package run.iknow.back.lock;

import java.util.Optional;
import run.iknow.back.audit.AuditStamp;

/** Deletion and restoration use the same version counter as ordinary updates. */
public interface OptimisticSoftDeleteStore<ID> {
    /** Only deleted rows expose a deletion stamp and its version. */
    Optional<Versioned<AuditStamp>> findVersionedDeletion(ID id);

    /** Delete an active row only at the expected version and advance the counter once. */
    boolean softDeleteIfVersion(ID id, long expectedVersion, AuditStamp stamp);

    /** Restore a deleted row only at the expected version and advance the counter once. */
    boolean restoreIfVersion(ID id, long expectedVersion, AuditStamp stamp);
}
