package example;

import example.domain.Note;
import example.domain.TenantNoteStore;
import example.domain.TenantNoteStore.Change;
import example.domain.TenantNoteStore.Query;
import example.domain.TenantNoteStore.Row;
import example.domain.TenantNoteStore.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import run.iknow.back.idempotency.IdempotencyKey;
import run.iknow.back.idempotency.IdempotencyResult;
import run.iknow.back.idempotency.JdbcIdempotency;
import run.iknow.back.tenant.TenantScope;

@Service
@Transactional(readOnly = true)
public class TenantNotes {
    private final TenantNoteStore store;
    private final JdbcTemplate db;

    public TenantNotes(TenantNoteStore store, JdbcTemplate db) {
        this.store = store;
        this.db = db;
    }

    @Transactional
    public IdempotencyResult create(TenantScope scope, String requestKey, Note note) {
        var writer = new Writer(scope);
        var key = new IdempotencyKey(writer.getActor(), "tenant.note.create.v1:" + writer.getTenant(), requestKey);
        var input = (note.id() + ":" + note.topic()).getBytes(StandardCharsets.UTF_8);
        return Objects.requireNonNull(db.execute((ConnectionCallback<IdempotencyResult>)
                connection -> JdbcIdempotency.execute(connection, key, input, () -> {
                    store.insert(writer, note);
                    return Long.toString(note.id());
                })));
    }

    public Optional<Row> find(TenantScope scope, long id) {
        return store.find(new Query(scope), id);
    }

    public List<Row> list(TenantScope scope, long afterId, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Expected limit from 1 to 100");
        return store.list(new Query(scope), afterId, limit);
    }

    @Transactional
    public boolean edit(TenantScope scope, Note note, long version) {
        return store.change(new Writer(scope), note, version, Change.EDIT) == 1;
    }

    @Transactional
    public boolean delete(TenantScope scope, long id, long version) {
        return store.change(new Writer(scope), new Note(id, ""), version, Change.DELETE) == 1;
    }

    @Transactional
    public boolean restore(TenantScope scope, long id, long version) {
        return store.change(new Writer(scope), new Note(id, ""), version, Change.RESTORE) == 1;
    }
}
