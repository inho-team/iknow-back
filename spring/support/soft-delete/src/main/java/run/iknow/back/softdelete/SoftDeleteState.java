package run.iknow.back.softdelete;

import java.util.Objects;
import java.util.Optional;
import run.iknow.back.audit.AuditStamp;

/** While deleted, the last write identifies the deletion. */
public record SoftDeleteState(boolean deleted, AuditStamp updated) {
    public SoftDeleteState {
        Objects.requireNonNull(updated);
    }

    public Optional<SoftDeleteState> softDelete(AuditStamp stamp) {
        return transition(true, stamp);
    }

    public Optional<SoftDeleteState> restore(AuditStamp stamp) {
        return transition(false, stamp);
    }

    private Optional<SoftDeleteState> transition(boolean target, AuditStamp stamp) {
        if (stamp.at().isBefore(updated.at()) || deleted == target) {
            return Optional.empty();
        }
        return Optional.of(new SoftDeleteState(target, stamp));
    }
}
