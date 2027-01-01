package example.storage.jpa;

import example.domain.Note;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.softdelete.SoftDeleteState;

// Hibernate reads persisted fields reflectively. Querydsl reads use projections to avoid stale entities.
@SuppressWarnings("UnusedVariable")
@Entity
@Table(name = "example_note")
public class NoteEntity {
    @Id
    private long id;

    @Column(nullable = false)
    private @Nullable String topic;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private @Nullable String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private @Nullable Instant createdAt;

    @Column(name = "updated_by", nullable = false, length = 128)
    private @Nullable String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private @Nullable Instant updatedAt;

    @Column(nullable = false)
    private boolean deleted;

    protected NoteEntity() {}

    NoteEntity(Note note, AuditStamp stamp) {
        this.id = note.id();
        this.topic = note.topic();
        createdBy = updatedBy = stamp.actor();
        createdAt = updatedAt = stamp.at();
    }

    SoftDeleteState state() {
        return new SoftDeleteState(
                deleted, new AuditStamp(Objects.requireNonNull(updatedBy), Objects.requireNonNull(updatedAt)));
    }

    boolean apply(SoftDeleteState next) {
        deleted = next.deleted();
        updatedBy = next.updated().actor();
        updatedAt = next.updated().at();
        return true;
    }

    boolean update(String value, AuditStamp stamp) {
        if (deleted || stamp.at().isBefore(Objects.requireNonNull(updatedAt))) {
            return false;
        }
        topic = value;
        updatedBy = stamp.actor();
        updatedAt = stamp.at();
        return true;
    }
}
