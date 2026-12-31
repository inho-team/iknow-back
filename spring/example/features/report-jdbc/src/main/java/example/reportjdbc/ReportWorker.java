package example.reportjdbc;

import example.jdbc.WorkflowMetrics;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@EnableScheduling
@ConditionalOnProperty(
        prefix = "example.workflows",
        name = {"enabled", "worker"},
        havingValue = "true")
public class ReportWorker {
    private final WorkflowMetrics metrics;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    ReportWorker(WorkflowMetrics metrics, JdbcTemplate db, TransactionTemplate tx) {
        this.metrics = metrics;
        this.db = db;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${example.workflows.interval:1000}")
    public void run() {
        record Outcome(String id, String result) {}
        var log = org.slf4j.LoggerFactory.getLogger(ReportWorker.class);
        try {
            var completed = tx.execute(status -> {
                var jobs = db.queryForList(
                        """
                        SELECT id FROM workflow_item WHERE kind='job' AND current_value='queued'
                        ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
                        """,
                        String.class);
                if (jobs.isEmpty()) return java.util.Optional.<Outcome>empty();
                var id = jobs.get(0);
                int inserted = db.update(
                        """
                        INSERT INTO workflow_report(job_id,note_id,title,revision)
                        SELECT j.id,n.id,n.current_value,n.revision FROM workflow_item j
                        JOIN workflow_item n ON n.id=j.original_value AND n.owner_id=j.owner_id AND n.kind='note'
                        WHERE j.id=?
                        """,
                        id);
                String result = inserted == 1 ? "succeeded" : "failed";
                db.update(
                        "UPDATE workflow_item SET current_value=?, completed_at=CURRENT_TIMESTAMP WHERE id=?",
                        result,
                        id);
                return java.util.Optional.of(new Outcome(id, result));
            });
            if (completed == null || completed.isEmpty()) return;
            var outcome = completed.get();
            metrics.job(outcome.result());
            if ("failed".equals(outcome.result())) {
                log.warn("event=report_failed jobId={} reason=SOURCE_MISSING", outcome.id());
            }
        } catch (org.springframework.dao.DataAccessException failure) {
            metrics.job("error");
            log.error(
                    "event=report_failed reason=DATABASE_ERROR type={}",
                    failure.getClass().getSimpleName());
        }
    }
}
