package example;

import example.domain.Note;
import example.domain.NoteStore;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.idempotency.IdempotencyKey;
import run.iknow.back.idempotency.IdempotencyResult;
import run.iknow.back.idempotency.JdbcIdempotency;

@Service
public class IdempotentNotes {
    private final NoteStore notes;
    private final JdbcTemplate db;

    public IdempotentNotes(NoteStore notes, JdbcTemplate db) {
        this.notes = notes;
        this.db = db;
    }

    @Transactional
    public IdempotencyResult create(String requestKey, Note note, AuditStamp stamp) {
        var key = new IdempotencyKey(stamp.actor(), "note.create.v1", requestKey);
        byte[] input = (note.id() + ":" + note.topic()).getBytes(StandardCharsets.UTF_8);
        return Objects.requireNonNull(db.execute((ConnectionCallback<IdempotencyResult>)
                connection -> JdbcIdempotency.execute(connection, key, input, () -> {
                    notes.insert(note, stamp);
                    return Long.toString(note.id());
                })));
    }
}
