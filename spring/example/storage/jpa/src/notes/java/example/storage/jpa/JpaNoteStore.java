package example.storage.jpa;

import com.querydsl.core.types.Projections;
import com.querydsl.jpa.JPQLTemplates;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.querydsl.jpa.impl.JPAUpdateClause;
import example.domain.Note;
import example.domain.NoteSearch;
import example.domain.NoteStore;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.lock.Versioned;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;
import run.iknow.back.search.SearchRequest;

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
        return write(note, stamp, null);
    }

    @Override
    @Transactional
    public boolean updateIfVersion(Note note, long expectedVersion, AuditStamp stamp) {
        return write(note, stamp, expectedVersion);
    }

    private boolean write(Note note, AuditStamp stamp, @Nullable Long expected) {
        return mutation(note.id(), stamp, false, expected)
                        .set(QNoteEntity.noteEntity.topic, note.topic())
                        .execute()
                == 1;
    }

    @Override
    @Transactional
    public boolean softDelete(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, true, null);
    }

    @Override
    @Transactional
    public boolean softDeleteIfVersion(Long id, long expectedVersion, AuditStamp stamp) {
        return changeDeletion(id, stamp, true, expectedVersion);
    }

    @Override
    @Transactional
    public boolean restore(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, false, null);
    }

    @Override
    @Transactional
    public boolean restoreIfVersion(Long id, long expectedVersion, AuditStamp stamp) {
        return changeDeletion(id, stamp, false, expectedVersion);
    }

    private boolean changeDeletion(long id, AuditStamp stamp, boolean deleted, @Nullable Long expected) {
        return mutation(id, stamp, !deleted, expected)
                        .set(QNoteEntity.noteEntity.deleted, deleted)
                        .execute()
                == 1;
    }

    private JPAUpdateClause mutation(long id, AuditStamp stamp, boolean deleted, @Nullable Long expected) {
        // Bulk JPQL bypasses automatic @Version handling. All reads use projections.
        entities.flush();
        var note = QNoteEntity.noteEntity;
        var query = queries.update(note)
                .set(note.updatedBy, stamp.actor())
                .set(note.updatedAt, stamp.at())
                .set(note.version, note.version.add(1L))
                .where(note.id.eq(id), note.deleted.eq(deleted), note.updatedAt.loe(stamp.at()));
        if (expected != null) {
            query.where(note.version.eq(expected));
        }
        return query;
    }

    @Override
    public Optional<Versioned<Note>> findVersioned(Long id) {
        var note = QNoteEntity.noteEntity;
        return Optional.ofNullable(queries.select(note.topic, note.version)
                        .from(note)
                        .where(note.id.eq(id), note.deleted.isFalse())
                        .fetchOne())
                .map(row -> new Versioned<>(
                        new Note(id, Objects.requireNonNull(row.get(note.topic))),
                        Objects.requireNonNull(row.get(note.version))));
    }

    @Override
    public Optional<Versioned<AuditStamp>> findVersionedDeletion(Long id) {
        var note = QNoteEntity.noteEntity;
        return Optional.ofNullable(queries.select(note.updatedBy, note.updatedAt, note.version)
                        .from(note)
                        .where(note.id.eq(id), note.deleted.isTrue())
                        .fetchOne())
                .map(row -> new Versioned<>(
                        new AuditStamp(
                                Objects.requireNonNull(row.get(note.updatedBy)),
                                Objects.requireNonNull(row.get(note.updatedAt))),
                        Objects.requireNonNull(row.get(note.version))));
    }

    @Override
    public Optional<AuditStamp> findDeletionById(Long id) {
        return findVersionedDeletion(id).map(Versioned::value);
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

    @Override
    public Slice<Note> search(SearchRequest<NoteSearch, Note> request) {
        var note = QNoteEntity.noteEntity;
        var query = activeNotes();
        var criteria = request.criteria();
        criteria.topic().ifPresent(topic -> query.where(note.topic.eq(topic)));
        criteria.created().from().ifPresent(from -> query.where(note.createdAt.goe(from)));
        criteria.created().until().ifPresent(until -> query.where(note.createdAt.lt(until)));
        boolean desc = criteria.order().descending();
        request.afterKey().ifPresent(key -> {
            var idMatch = desc ? note.id.lt(key.id()) : note.id.gt(key.id());
            if (criteria.byTopic()) {
                var topicMatch = desc ? note.topic.lt(key.topic()) : note.topic.gt(key.topic());
                query.where(topicMatch.or(note.topic.eq(key.topic()).and(idMatch)));
            } else {
                query.where(idMatch);
            }
        });
        if (criteria.byTopic()) {
            query.orderBy(desc ? note.topic.desc() : note.topic.asc());
        }
        query.orderBy(desc ? note.id.desc() : note.id.asc());
        var page = request.page();
        return page.slice(query.offset(page.offset()).limit(page.fetchLimit()).fetch());
    }
}
