package example.storage.jdbc;

import example.domain.Note;
import example.domain.NoteStore;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

@Component
record JdbcNoteStore(JdbcTemplate db) implements NoteStore {
    private static final RowMapper<Note> ROW = (rs, row) -> new Note(rs.getLong("id"), rs.getString("topic"));

    @Override
    public void save(Note note) {
        db.update("INSERT INTO example_note (id, topic) VALUES (?, ?)", note.id(), note.topic());
    }

    @Override
    public Optional<Note> findById(long id) {
        return db.query("SELECT id, topic FROM example_note WHERE id = ?", ROW, id).stream()
                .findFirst();
    }

    @Override
    public List<Note> findByTopic(String topic) {
        return db.query("SELECT id, topic FROM example_note WHERE topic = ? ORDER BY id", ROW, topic);
    }
}
