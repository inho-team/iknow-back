package example.report;

import example.shared.Item;
import example.shared.JobId;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;

public interface ReportRepository {
    boolean sourceExists(Owner owner, NoteId noteId);

    Item create(Owner owner, RequestKey key, NoteId value);

    Optional<Item> find(Owner owner, JobId id);

    Optional<ReportResponse> result(Owner owner, JobId jobId);
}
