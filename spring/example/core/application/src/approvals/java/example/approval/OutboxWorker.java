package example.approval;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "example.approvals.enabled", havingValue = "true")
public class OutboxWorker {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final LongAdder dead = new LongAdder();

    public OutboxWorker(JdbcTemplate db, TransactionTemplate tx) {
        this.db = db;
        this.tx = tx;
    }

    public long deadCount() {
        return dead.sum();
    }

    record Job(long id, String event, UUID subject, int attempts) {}

    @Scheduled(
            fixedDelayString = "${example.approvals.interval:1000}",
            initialDelayString = "${example.approvals.interval:1000}")
    public void run() {
        tx.executeWithoutResult(status -> {
            var jobs = db.query(
                    """
 SELECT id,event,subject,attempts FROM approval_outbox WHERE status='pending' AND next_attempt_at<=now()
 ORDER BY next_attempt_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
 """,
                    (rs, n) -> new Job(rs.getLong(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getInt(4)));
            if (jobs.isEmpty()) return;
            var job = jobs.get(0);
            db.update("UPDATE approval_outbox SET status='processing' WHERE id=?", job.id());
            var point = status.createSavepoint();
            try {
                process(job);
                db.update("UPDATE approval_outbox SET status='done',finished_at=now() WHERE id=?", job.id());
            } catch (RuntimeException ex) {
                status.rollbackToSavepoint(point);
                retry(job, ex);
            } finally {
                status.releaseSavepoint(point);
            }
        });
    }

    private void process(Job job) {
        switch (job.event()) {
            case "SETTLE" -> {
                db.update(
                        """
 INSERT INTO settlement_line SELECT s.id,r.id,r.amount_minor,r.currency
 FROM settlement_report s JOIN approval_request r ON r.org_id=s.org_id
 WHERE s.id=? AND r.status='PAID' AND r.paid_at<=s.requested_at
 AND (r.paid_at AT TIME ZONE 'UTC')::date BETWEEN s.starts AND s.ends
 ON CONFLICT DO NOTHING
 """,
                        job.subject());
                if (db.update("UPDATE settlement_report SET status='done' WHERE id=?", job.subject()) != 1)
                    throw new IllegalStateException("Missing report");
            }
            case "CREATE", "EDIT", "SUBMITTED", "CANCELLED", "APPROVED", "REJECTED", "PAID" -> org.slf4j.LoggerFactory
                    .getLogger(OutboxWorker.class)
                    .info("event=approval_notification_stub eventId={} kind={}", job.id(), job.event());
            default -> throw new IllegalStateException("Unknown event");
        }
    }

    private void retry(Job job, RuntimeException ex) {
        int attempts = job.attempts() + 1;
        boolean exhausted = attempts >= 5;
        int seconds =
                (1 << Math.min(attempts, 10)) + ThreadLocalRandom.current().nextInt(3);
        db.update(
                """
 UPDATE approval_outbox SET status=?,attempts=?,next_attempt_at=now()+?*interval '1 second',
 finished_at=CASE WHEN ? THEN now() END WHERE id=?
 """,
                exhausted ? "dead" : "pending",
                attempts,
                seconds,
                exhausted,
                job.id());
        if (exhausted) {
            dead.increment();
            if (job.event().equals("SETTLE"))
                db.update("UPDATE settlement_report SET status='dead' WHERE id=?", job.subject());
        }
        org.slf4j.LoggerFactory.getLogger(OutboxWorker.class)
                .warn(
                        "event=approval_retry eventId={} attempts={} dead={} type={}",
                        job.id(),
                        attempts,
                        exhausted,
                        ex.getClass().getSimpleName());
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanup() {
        db.update(
                """
 DELETE FROM approval_outbox WHERE id IN (SELECT id FROM approval_outbox
 WHERE (status='done' AND finished_at<now()-interval '30 days') OR (status='dead' AND finished_at<now()-interval '90 days')
 ORDER BY finished_at LIMIT 100 FOR UPDATE SKIP LOCKED)
 """);
    }
}
