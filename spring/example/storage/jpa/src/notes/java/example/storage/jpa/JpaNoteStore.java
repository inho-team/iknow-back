package example.storage.jpa;

import com.querydsl.jpa.JPQLTemplates;
import com.querydsl.jpa.impl.JPAQueryFactory;
import example.domain.Note;
import example.domain.NoteStore;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class JpaNoteStore implements NoteStore {
    private final EntityManager entities;
    private final JPAQueryFactory queries;

    public JpaNoteStore(EntityManager entities) {
        this.entities = entities;
        this.queries = new JPAQueryFactory(JPQLTemplates.DEFAULT, entities);
    }

    @Override
    @Transactional
    public void save(Note note) {
        entities.persist(new NoteEntity(note));
    }

    @Override
    public Optional<Note> findById(long id) {
        return Optional.ofNullable(entities.find(NoteEntity.class, id)).map(NoteEntity::toDomain);
    }

    @Override
    public List<Note> findByTopic(String topic) {
        var note = QNoteEntity.noteEntity;
        return queries.selectFrom(note).where(note.topic.eq(topic)).orderBy(note.id.asc()).fetch().stream()
                .map(NoteEntity::toDomain)
                .toList();
    }
}
