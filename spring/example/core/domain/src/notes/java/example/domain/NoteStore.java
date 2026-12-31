package example.domain;

import java.util.List;
import java.util.Optional;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;

public interface NoteStore {
    void save(Note note);

    Optional<Note> findById(long id);

    List<Note> findByTopic(String topic);

    Slice<Note> pageByTopic(String topic, PageRequest<Long> request);
}
