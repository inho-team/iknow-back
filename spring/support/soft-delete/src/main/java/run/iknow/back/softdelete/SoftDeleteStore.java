package run.iknow.back.softdelete;

import java.util.Optional;
import run.iknow.back.audit.AuditStamp;

/** Ordinary reads and updates must exclude deleted rows. Transitions are atomic. */
public interface SoftDeleteStore<ID> {
    /** Returns false for a missing or deleted row, or a stamp older than the last write. */
    boolean softDelete(ID id, AuditStamp stamp);

    /** Returns false for a missing or active row, or a stamp older than the deletion. */
    boolean restore(ID id, AuditStamp stamp);

    /** Returns the current deletion stamp only while the row is deleted. */
    Optional<AuditStamp> findDeletionById(ID id);
}
