package run.iknow.back.audit;

import java.time.Instant;

/** Original creation and most recent modification of a row. */
public record AuditInfo(AuditStamp created, AuditStamp updated) {
    public AuditInfo {
        if (updated.at().isBefore(created.at())) {
            throw new IllegalArgumentException("Modification cannot precede creation");
        }
    }

    public AuditInfo(String createdBy, Instant createdAt, String updatedBy, Instant updatedAt) {
        this(new AuditStamp(createdBy, createdAt), new AuditStamp(updatedBy, updatedAt));
    }

    public static AuditInfo initial(AuditStamp stamp) {
        return new AuditInfo(stamp, stamp);
    }

    public AuditInfo modified(AuditStamp stamp) {
        if (stamp.at().isBefore(updated.at())) {
            throw new IllegalArgumentException("Modification cannot precede the previous write");
        }
        return new AuditInfo(created, stamp);
    }
}
