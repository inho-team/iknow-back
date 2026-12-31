package example.note;

import example.shared.Item;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class NoteService {
    private final NoteRepository notes;

    NoteService(NoteRepository notes) {
        this.notes = notes;
    }

    boolean exists(Owner owner, NoteId id) {
        return notes.find(owner, id).isPresent();
    }

    Optional<Item> create(Owner owner, RequestKey key, NoteTitle title) {
        var item = notes.create(owner, key, title);
        return item.original().equals(title.value()) ? Optional.of(item) : Optional.empty();
    }

    Optional<Item> find(Owner owner, NoteId id) {
        return notes.find(owner, id);
    }

    Optional<Item> edit(Owner owner, NoteId id, RevisionTag revision, NoteTitle title) {
        return notes.update(owner, id, revision, title);
    }
}
