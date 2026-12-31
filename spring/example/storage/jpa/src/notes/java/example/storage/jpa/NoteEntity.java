package example.storage.jpa;

import example.domain.Note;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "example_note")
public class NoteEntity {
    @Id
    private long id;

    @Column(nullable = false)
    private @Nullable String topic;

    protected NoteEntity() {}

    NoteEntity(Note note) {
        this.id = note.id();
        this.topic = note.topic();
    }

    Note toDomain() {
        return new Note(id, Objects.requireNonNull(topic));
    }
}
