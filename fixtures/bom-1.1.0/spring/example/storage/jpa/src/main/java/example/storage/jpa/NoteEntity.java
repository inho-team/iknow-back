package example.storage.jpa;

import example.domain.Note;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "example_note")
public class NoteEntity {
    @Id
    private long id;

    @Column(nullable = false)
    private String topic;

    protected NoteEntity() {
    }

    NoteEntity(Note note) {
        this.id = note.id();
        this.topic = note.topic();
    }

    Note toDomain() {
        return new Note(id, topic);
    }
}
