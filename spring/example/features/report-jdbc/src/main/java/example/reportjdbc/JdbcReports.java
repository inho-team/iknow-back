package example.reportjdbc;

import example.jdbc.JdbcItems;
import example.report.ReportRepository;
import example.report.ReportResponse;
import example.shared.Item;
import example.shared.JobId;
import example.shared.NoteId;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcReports(JdbcItems items, JdbcTemplate db) implements ReportRepository {
    @Override
    public boolean sourceExists(Owner owner, NoteId noteId) {
        return items.find(owner, "note", noteId.value()).isPresent();
    }

    @Override
    public Item create(Owner owner, RequestKey key, NoteId value) {
        return items.create(owner, "job", key, value.value());
    }

    @Override
    public Optional<Item> find(Owner owner, JobId id) {
        return items.find(owner, "job", id.value());
    }

    @Override
    public Optional<ReportResponse> result(Owner owner, JobId jobId) {
        return db
                .query(
                        """
                SELECT r.* FROM workflow_report r JOIN workflow_item j ON r.job_id=j.id
                WHERE j.owner_id=? AND j.id=? AND j.kind='job' AND j.current_value='succeeded'
                """,
                        (rs, n) -> new ReportResponse(
                                rs.getString("note_id"),
                                rs.getString("title"),
                                rs.getLong("revision"),
                                rs.getObject("generated_at", java.time.OffsetDateTime.class)
                                        .toInstant()
                                        .toString()),
                        owner.storageKey(),
                        jobId.value())
                .stream()
                .findFirst();
    }
}
