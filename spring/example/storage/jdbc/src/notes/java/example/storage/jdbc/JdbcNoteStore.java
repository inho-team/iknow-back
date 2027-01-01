package example.storage.jdbc;

import example.domain.Note;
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
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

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
    public boolean update(Note note, AuditStamp stamp) {
        var at = stamp.at().atOffset(ZoneOffset.UTC);
        return db.update(
                        """
                UPDATE example_note SET topic = ?, updated_by = ?, updated_at = ?
                WHERE id = ? AND deleted = FALSE AND updated_at <= ?
                """,
                        note.topic(),
                        stamp.actor(),
                        at,
                        note.id(),
                        at)
                == 1;
    }

    @Override
    public boolean softDelete(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, true);
    }

    @Override
    public boolean restore(Long id, AuditStamp stamp) {
        return changeDeletion(id, stamp, false);
    }

    private boolean changeDeletion(long id, AuditStamp stamp, boolean deleted) {
        var at = stamp.at().atOffset(ZoneOffset.UTC);
        return db.update(
                        """
                UPDATE example_note SET deleted = ?, updated_by = ?, updated_at = ?
                WHERE id = ? AND deleted <> ? AND updated_at <= ?
                """,
                        deleted,
                        stamp.actor(),
                        at,
                        id,
                        deleted,
                        at)
                == 1;
    }

    @Override
    public Optional<AuditStamp> findDeletionById(Long id) {
        return db
                .query(
                        "SELECT updated_by, updated_at FROM example_note WHERE id = ? AND deleted = TRUE",
                        (rs, row) -> new AuditStamp(
                                rs.getString("updated_by"),
                                rs.getObject("updated_at", OffsetDateTime.class).toInstant()),
                        id)
                .stream()
                .findFirst();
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
}
