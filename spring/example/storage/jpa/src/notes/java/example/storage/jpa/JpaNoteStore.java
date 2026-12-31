package example.storage.jpa;

import com.querydsl.jpa.JPQLTemplates;
import com.querydsl.jpa.impl.JPAQueryFactory;
import example.domain.Note;
import example.domain.NoteStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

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
        NoteStore.super.save(note);
    }

    @Override
    @Transactional
    public void insert(Note note, AuditStamp stamp) {
        entities.persist(new NoteEntity(note, stamp));
    }

    @Override
    @Transactional
    public boolean update(Note note, AuditStamp stamp) {
        // Locking a managed entity alone does not refresh its cached modification time.
        entities.flush();
        var row = entities.find(NoteEntity.class, note.id(), LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            return false;
        }
        entities.refresh(row);
        return row.update(note.topic(), stamp);
    }

    @Override
    public Optional<AuditInfo> findAuditById(long id) {
        return Optional.ofNullable(entities.find(NoteEntity.class, id)).map(NoteEntity::audit);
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

    @Override
    public Slice<Note> pageByTopic(String topic, PageRequest<Long> request) {
        var note = QNoteEntity.noteEntity;
        var query = queries.selectFrom(note).where(note.topic.eq(topic));
        request.after().ifPresent(key -> query.where(note.id.gt(key)));
        var rows = query.orderBy(note.id.asc()).offset(request.offset()).limit(request.fetchLimit()).fetch().stream()
                .map(NoteEntity::toDomain)
                .toList();
        return request.slice(rows);
    }
}
