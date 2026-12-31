package example.jdbc;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class WorkflowCleanup {
    private final WorkflowMetrics metrics;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final boolean deleteExpired;
    private final int days;
    private final Optional<ReportRetention> retention;

    WorkflowCleanup(
            WorkflowMetrics metrics,
            JdbcTemplate db,
            TransactionTemplate tx,
            Optional<ReportRetention> retention,
            @Value("${example.workflows.cleanup:false}") boolean deleteExpired,
            @Value("${example.workflows.retention-days:30}") int days) {
        if (days < 1) throw new IllegalArgumentException("Report retention must be at least one day");
        this.metrics = metrics;
        this.db = db;
        this.tx = tx;
        this.retention = retention;
        this.deleteExpired = deleteExpired;
        this.days = days;
    }

    @Scheduled(fixedDelayString = "${example.workflows.cleanup-delay:60000}")
    public void run() {
        record Deleted(int quotas, int sessions, int jobs) {}
        var deleted = tx.execute(status -> {
            var now = Objects.requireNonNull(db.queryForObject("SELECT CURRENT_TIMESTAMP", OffsetDateTime.class));
            int quotas = db.update(
                    """
                    DELETE FROM workflow_quota WHERE bucket IN (
                      SELECT bucket FROM workflow_quota WHERE until_ms<=? ORDER BY until_ms LIMIT 1000
                    ) AND until_ms<=?
                    """,
                    now.toInstant().toEpochMilli(),
                    now.toInstant().toEpochMilli());
            if (!deleteExpired) return new Deleted(quotas, 0, 0);
            int sessions = db.update(
                    """
                    DELETE FROM workflow_token WHERE token_hash IN (
                      SELECT token_hash FROM workflow_token WHERE expires_at<=? ORDER BY expires_at LIMIT 1000
                    ) AND expires_at<=?
                    """,
                    now,
                    now);
            int jobs = retention
                    .map(policy -> policy.deleteCompletedBefore(now.minusDays(days)))
                    .orElse(0);
            if (sessions + jobs > 0)
                LoggerFactory.getLogger(WorkflowCleanup.class)
                        .info("Workflow cleanup selected sessions={} jobs={}", sessions, jobs);
            return new Deleted(quotas, sessions, jobs);
        });
        if (deleted != null) {
            metrics.deleted("quota", deleted.quotas());
            metrics.deleted("session", deleted.sessions());
            metrics.deleted("job", deleted.jobs());
        }
    }
}
