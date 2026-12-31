package example.note;

import example.shared.Item;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;

public interface NoteRepository {
    Item create(Owner owner, RequestKey key, NoteTitle value);

    Optional<Item> find(Owner owner, NoteId id);

    Optional<Item> update(Owner owner, NoteId id, RevisionTag revision, NoteTitle title);
}
