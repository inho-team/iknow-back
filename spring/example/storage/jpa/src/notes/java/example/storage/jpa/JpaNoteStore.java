package example.storage.jpa;

import com.querydsl.core.types.Projections;
import com.querydsl.jpa.JPQLTemplates;
import com.querydsl.jpa.impl.JPAQuery;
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
        return locked(note.id()).map(row -> row.update(note.topic(), stamp)).orElse(false);
    }

    @Override
    @Transactional
    public boolean softDelete(Long id, AuditStamp stamp) {
        return locked(id)
                .flatMap(row -> row.state().softDelete(stamp).map(row::apply))
                .orElse(false);
    }

    @Override
    @Transactional
    public boolean restore(Long id, AuditStamp stamp) {
        return locked(id)
                .flatMap(row -> row.state().restore(stamp).map(row::apply))
                .orElse(false);
    }

    private Optional<NoteEntity> locked(long id) {
        // Locking a managed entity alone does not refresh its cached modification time.
        entities.flush();
        var row = entities.find(NoteEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            return Optional.empty();
        }
        entities.refresh(row);
        return Optional.of(row);
    }

    @Override
    public Optional<AuditStamp> findDeletionById(Long id) {
        var note = QNoteEntity.noteEntity;
        return Optional.ofNullable(
                queries.select(Projections.constructor(AuditStamp.class, note.updatedBy, note.updatedAt))
                        .from(note)
                        .where(note.id.eq(id), note.deleted.isTrue())
                        .fetchOne());
    }

    @Override
    public Optional<AuditInfo> findAuditById(long id) {
        var note = QNoteEntity.noteEntity;
        return Optional.ofNullable(queries.select(Projections.constructor(
                        AuditInfo.class, note.createdBy, note.createdAt, note.updatedBy, note.updatedAt))
                .from(note)
                .where(note.id.eq(id), note.deleted.isFalse())
                .fetchOne());
    }

    private JPAQuery<Note> activeNotes() {
        var note = QNoteEntity.noteEntity;
        return queries.select(Projections.constructor(Note.class, note.id, note.topic))
                .from(note)
                .where(note.deleted.isFalse());
    }

    @Override
    public Optional<Note> findById(long id) {
        return Optional.ofNullable(
                activeNotes().where(QNoteEntity.noteEntity.id.eq(id)).fetchOne());
    }

    @Override
    public List<Note> findByTopic(String topic) {
        var note = QNoteEntity.noteEntity;
        return activeNotes().where(note.topic.eq(topic)).orderBy(note.id.asc()).fetch();
    }

    @Override
    public Slice<Note> pageByTopic(String topic, PageRequest<Long> request) {
        var note = QNoteEntity.noteEntity;
        var query = activeNotes().where(note.topic.eq(topic));
        request.after().ifPresent(key -> query.where(note.id.gt(key)));
        return request.slice(query.orderBy(note.id.asc())
                .offset(request.offset())
                .limit(request.fetchLimit())
                .fetch());
    }
}
