package example.reportjdbc;

import example.jdbc.ReportRetention;
import java.time.OffsetDateTime;
import java.util.Collections;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcReportRetention(JdbcTemplate db) implements ReportRetention {
    @Override
    public int deleteCompletedBefore(OffsetDateTime cutoff) {
        var jobs = db.queryForList(
                """
                SELECT id FROM workflow_item WHERE kind='job' AND current_value IN ('succeeded','failed')
                AND NOT retention_hold AND completed_at<=? ORDER BY completed_at,id LIMIT 100 FOR UPDATE SKIP LOCKED
                """,
                String.class,
                cutoff);
        if (jobs.isEmpty()) return 0;
        var slots = String.join(",", Collections.nCopies(jobs.size(), "?"));
        var ids = jobs.toArray();
        db.update("DELETE FROM workflow_report WHERE job_id IN (" + slots + ")", ids);
        return db.update("DELETE FROM workflow_item WHERE kind='job' AND id IN (" + slots + ")", ids);
    }
}
