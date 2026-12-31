package example.domain;

import java.util.List;
import java.util.Optional;

public interface NoteStore {
    void save(Note note);

    Optional<Note> findById(long id);

    List<Note> findByTopic(String topic);
}
