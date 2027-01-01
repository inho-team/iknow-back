package example.domain;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import run.iknow.back.audit.AuditInfo;
import run.iknow.back.audit.AuditStamp;
import run.iknow.back.lock.OptimisticSoftDeleteStore;
import run.iknow.back.lock.OptimisticStore;
import run.iknow.back.pagination.PageRequest;
import run.iknow.back.pagination.Slice;
import run.iknow.back.search.SearchRequest;
import run.iknow.back.softdelete.SoftDeleteStore;

public interface NoteStore extends SoftDeleteStore<Long>, OptimisticStore<Long, Note>, OptimisticSoftDeleteStore<Long> {
    default void save(Note note) {
        insert(note, AuditStamp.now("system", Clock.systemUTC()));
    }

    void insert(Note note, AuditStamp stamp);

    boolean update(Note note, AuditStamp stamp);

    Optional<AuditInfo> findAuditById(long id);

    Optional<Note> findById(long id);

    Slice<Note> search(SearchRequest<NoteSearch, Note> request);

    List<Note> findByTopic(String topic);

    Slice<Note> pageByTopic(String topic, PageRequest<Long> request);
}
