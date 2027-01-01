package example.storage.jdbc;

import example.domain.Note;
import example.domain.NoteSearch;
import example.domain.NoteStore;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.lock.Versioned;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;
import run.iknow.back.search.SearchRequest;

@Component
record JdbcNoteStore(JdbcTemplate db) implements NoteStore {
    private static final RowMapper<Note> ROW = (rs, row) -> new Note(rs.getLong("id"), rs.getString("topic"));

    @Override
    public void insert(Note note, AuditStamp stamp) {
        var at = stamp.at().atOffset(ZoneOffset.UTC);
        db.update(
                """
                INSERT INTO example_note (id, topic, created_by, created_at, updated_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                note.id(),
                note.topic(),
                stamp.actor(),
                at,
                stamp.actor(),
                at);
    }

    @Override
    public Optional<Versioned<Note>> findVersioned(Long id) {
        return db
                .query(
                        "SELECT id, topic, version FROM example_note WHERE id = ? AND deleted = FALSE",
                        (rs, row) -> new Versioned<>(
                                new Note(rs.getLong("id"), rs.getString("topic")), rs.getLong("version")),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Versioned<AuditStamp>> findVersionedDeletion(Long id) {
        return db
                .query(
                        "SELECT updated_by, updated_at, version FROM example_note WHERE id = ? AND deleted = TRUE",
                        (rs, row) -> new Versioned<>(
                                new AuditStamp(
                                        rs.getString("updated_by"),
                                        rs.getObject("updated_at", OffsetDateTime.class)
                                                .toInstant()),
                                rs.getLong("version")),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean update(Note note, AuditStamp stamp) {
        return write(note, stamp, null);
    }

    @Override
    public boolean updateIfVersion(Note note, long expectedVersion, AuditStamp stamp) {
        return write(note, stamp, expectedVersion);
    }

    private boolean write(Note note, AuditStamp stamp, @org.jspecify.annotations.Nullable Long expected) {
        var at = stamp.at().atOffset(ZoneOffset.UTC);
        return db.update(
                        """
                UPDATE example_note SET topic = ?, updated_by = ?, updated_at = ?, version = version + 1
                WHERE id = ? AND deleted = FALSE AND updated_at <= ? AND version = COALESCE(?, version)
                """,
                        note.topic(),
                        stamp.actor(),
                        at,
                        note.id(),
                        at,
                        expected)
                == 1;
    }

    @Override
    public boolean softDelete(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, true, null);
    }

    @Override
    public boolean softDeleteIfVersion(Long id, long expectedVersion, AuditStamp stamp) {
        return changeDeletion(id, stamp, true, expectedVersion);
    }

    @Override
    public boolean restore(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, false, null);
    }

    @Override
    public boolean restoreIfVersion(Long id, long expectedVersion, AuditStamp stamp) {
        return changeDeletion(id, stamp, false, expectedVersion);
    }

    private boolean changeDeletion(
            long id, AuditStamp stamp, boolean deleted, @org.jspecify.annotations.Nullable Long expected) {
        var at = stamp.at().atOffset(ZoneOffset.UTC);
        return db.update(
                        """
                UPDATE example_note SET deleted = ?, updated_by = ?, updated_at = ?, version = version + 1
                WHERE id = ? AND deleted <> ? AND updated_at <= ? AND version = COALESCE(?, version)
                """,
                        deleted,
                        stamp.actor(),
                        at,
                        id,
                        deleted,
                        at,
                        expected)
                == 1;
    }

    @Override
    public Optional<AuditStamp> findDeletionById(Long id) {
        return findVersionedDeletion(id).map(Versioned::value);
    }

    @Override
    public Optional<AuditInfo> findAuditById(long id) {
        return db
                .query(
                        "SELECT created_by, created_at, updated_by, updated_at FROM example_note WHERE id = ? AND deleted = FALSE",
                        (rs, row) -> new AuditInfo(
                                rs.getString("created_by"),
                                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                                rs.getString("updated_by"),
                                rs.getObject("updated_at", OffsetDateTime.class).toInstant()),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Note> findById(long id) {
        return db.query("SELECT id, topic FROM example_note WHERE id = ? AND deleted = FALSE", ROW, id).stream()
                .findFirst();
    }

    @Override
    public List<Note> findByTopic(String topic) {
        return db.query(
                "SELECT id, topic FROM example_note WHERE topic = ? AND deleted = FALSE ORDER BY id", ROW, topic);
    }

    @Override
    public Slice<Note> pageByTopic(String topic, PageRequest<Long> request) {
        var rows = request.after().isPresent()
                ? db.query(
                        "SELECT id, topic FROM example_note WHERE topic = ? AND deleted = FALSE AND id > ? ORDER BY id LIMIT ?",
                        ROW,
                        topic,
                        request.after().orElseThrow(),
                        request.fetchLimit())
                : db.query(
                        "SELECT id, topic FROM example_note WHERE topic = ? AND deleted = FALSE ORDER BY id LIMIT ? OFFSET ?",
                        ROW,
                        topic,
                        request.fetchLimit(),
                        request.offset());
        return request.slice(rows);
    }

    @Override
    public Slice<Note> search(SearchRequest<NoteSearch, Note> request) {
        var criteria = request.criteria();
        var sql = new StringBuilder("SELECT id, topic FROM example_note WHERE deleted = FALSE");
        var args = new java.util.ArrayList<Object>();
        criteria.topic().ifPresent(topic -> {
            sql.append(" AND topic = ?");
            args.add(topic);
        });
        criteria.created().from().ifPresent(from -> {
            sql.append(" AND created_at >= ?");
            args.add(from.atOffset(ZoneOffset.UTC));
        });
        criteria.created().until().ifPresent(until -> {
            sql.append(" AND created_at < ?");
            args.add(until.atOffset(ZoneOffset.UTC));
        });
        boolean desc = criteria.order().descending();
        request.afterKey().ifPresent(key -> {
            if (criteria.byTopic()) {
                sql.append(
                        desc
                                ? " AND (topic < ? OR (topic = ? AND id < ?))"
                                : " AND (topic > ? OR (topic = ? AND id > ?))");
                args.add(key.topic());
                args.add(key.topic());
            } else {
                sql.append(desc ? " AND id < ?" : " AND id > ?");
            }
            args.add(key.id());
        });
        if (criteria.byTopic()) {
            sql.append(desc ? " ORDER BY topic DESC, id DESC" : " ORDER BY topic ASC, id ASC");
        } else {
            sql.append(desc ? " ORDER BY id DESC" : " ORDER BY id ASC");
        }
        sql.append(" LIMIT ? OFFSET ?");
        args.add(request.page().fetchLimit());
        args.add(request.page().offset());
        return request.page().slice(db.query(sql.toString(), ROW, args.toArray()));
    }
}
