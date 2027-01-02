package example.storage.jdbc;

import example.domain.Note;
import example.domain.TenantNoteStore;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

@Component
record JdbcTenantNotes(JdbcTemplate db) implements TenantNoteStore {
    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getLong(1), rs.getString(2), rs.getLong(3));
    private static final String ACTIVE =
            "SELECT id, topic, version FROM example_tenant_note WHERE tenant_id=? AND deleted=FALSE";

    @Override
    public void insert(Writer writer, Note note) {
        db.update(
                "INSERT INTO example_tenant_note (tenant_id,id,topic,created_by,updated_by) VALUES (?,?,?,?,?)",
                writer.getTenant(),
                note.id(),
                note.topic(),
                writer.getActor(),
                writer.getActor());
    }

    @Override
    public Optional<Row> find(Query query, long id) {
        return db.query(ACTIVE + " AND id=?", ROW, query.getTenant(), id).stream()
                .findFirst();
    }

    @Override
    public List<Row> list(Query query, long afterId, int limit) {
        return db.query(ACTIVE + " AND id>? ORDER BY id LIMIT ?", ROW, query.getTenant(), afterId, limit);
    }

    @Override
    public int change(Writer writer, Note note, long version, Change change) {
        return db.update(
                """
            UPDATE example_tenant_note SET topic=CASE WHEN ? THEN ? ELSE topic END,
              deleted=?,version=version+1,updated_by=?,updated_at=CURRENT_TIMESTAMP
            WHERE tenant_id=? AND id=? AND version=? AND deleted=?
            """,
                change == Change.EDIT,
                note.topic(),
                change == Change.DELETE,
                writer.getActor(),
                writer.getTenant(),
                note.id(),
                version,
                change == Change.RESTORE);
    }
}
