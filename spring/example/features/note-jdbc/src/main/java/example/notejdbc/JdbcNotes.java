package example.notejdbc;

import example.jdbc.JdbcItems;
import example.note.NoteRepository;
import example.note.NoteTitle;
import example.note.RevisionTag;
import example.shared.Item;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcNotes(JdbcItems items, JdbcTemplate db, TransactionTemplate tx) implements NoteRepository {
    @Override
    public Item create(Owner owner, RequestKey key, NoteTitle value) {
        return items.create(owner, "note", key, value.value());
    }

    @Override
    public Optional<Item> find(Owner owner, NoteId id) {
        return items.find(owner, "note", id.value());
    }

    @Override
    public Optional<Item> update(Owner owner, NoteId id, RevisionTag revision, NoteTitle title) {
        return tx.execute(status -> {
            int changed = db.update(
                    """
                    UPDATE workflow_item SET current_value=?, revision=revision+1
                    WHERE owner_id=? AND kind='note' AND id=? AND revision=?
                    """,
                    title.value(),
                    owner.storageKey(),
                    id.value(),
                    revision.value());
            return changed == 0 ? Optional.empty() : find(owner, id);
        });
    }
}
