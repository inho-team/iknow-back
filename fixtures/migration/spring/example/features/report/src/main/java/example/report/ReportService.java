package example.report;

import example.shared.Item;
import example.shared.JobId;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record ReportService(ReportRepository reports) {
    Optional<Item> submit(Owner owner, RequestKey key, NoteId noteId) {
        if (!reports.sourceExists(owner, noteId)) return Optional.empty();
        return Optional.of(reports.create(owner, key, noteId));
    }

    Optional<Item> find(Owner owner, JobId id) {
        return reports.find(owner, id);
    }

    Optional<ReportResponse> result(Owner owner, JobId id) {
        return reports.result(owner, id);
    }
}
