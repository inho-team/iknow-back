package example.jdbc;

import example.shared.DomainError;
import example.shared.Quota;
import example.shared.WorkflowFailure;
import java.time.OffsetDateTime;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class JdbcQuota implements Quota {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    private final WorkflowMetrics metrics;

    JdbcQuota(JdbcTemplate db, TransactionTemplate tx, WorkflowMetrics metrics) {
        this.metrics = metrics;
        this.db = db;
        this.tx = tx;
    }

    @Override
    public void take(String scope, String actor, int max, int seconds) {
        count(scope, actor, max, seconds, Event.REQUEST);
    }

    @Override
    public void login(String username, boolean matched) {
        count("login-failure", username, 5, 900, matched ? Event.LOGIN_SUCCESS : Event.LOGIN_FAILURE);
    }

    private record Window(int hits, long until) {}

    private enum Event {
        REQUEST,
        LOGIN_SUCCESS,
        LOGIN_FAILURE
    }

    private long databaseMillis() {
        // PostgreSQL CURRENT_TIMESTAMP is fixed before the wait for SELECT FOR UPDATE.
        String sql = db.execute((ConnectionCallback<String>)
                connection -> "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                        ? "SELECT statement_timestamp()"
                        : "SELECT CURRENT_TIMESTAMP");
        return Objects.requireNonNull(db.queryForObject(sql, OffsetDateTime.class))
                .toInstant()
                .toEpochMilli();
    }

    private void count(String scope, String actor, int max, int seconds, Event event) {
        String bucket = Digests.digest(scope + ":" + actor);
        // Concurrent first requests can both see an empty bucket. Retry after rollback.
        for (int attempt = 0; ; attempt++) {
            try {
                tx.executeWithoutResult(status -> {
                    var window = db
                            .query(
                                    "SELECT hits,until_ms FROM workflow_quota WHERE bucket=? FOR UPDATE",
                                    (rs, n) -> new Window(rs.getInt(1), rs.getLong(2)),
                                    bucket)
                            .stream()
                            .findFirst()
                            .orElse(null);
                    if (window == null) {
                        db.update("INSERT INTO workflow_quota(bucket,hits,until_ms) VALUES (?,0,0)", bucket);
                    }
                    long now = databaseMillis();
                    if (window == null || window.until() <= now) {
                        window = new Window(0, now + seconds * 1000L);
                    }
                    int hits = window.hits();
                    long until = window.until();
                    if (hits >= max) throw new WorkflowFailure(new DomainError.RateLimited((until - now + 999) / 1000));
                    if (event == Event.LOGIN_SUCCESS) {
                        db.update("DELETE FROM workflow_quota WHERE bucket=?", bucket);
                    } else {
                        if (event == Event.LOGIN_FAILURE && hits + 1 == max) until = now + 60000;
                        db.update(
                                "UPDATE workflow_quota SET hits=?,until_ms=? WHERE bucket=?", hits + 1, until, bucket);
                    }
                });
                return;
            } catch (WorkflowFailure failure) {
                if (!(failure.error() instanceof DomainError.RateLimited limited)) throw failure;
                metrics.rejected(scope);
                org.slf4j.LoggerFactory.getLogger(JdbcQuota.class)
                        .warn("event=rate_limit scope={} bucket={} retrySeconds={}", scope, bucket, limited.seconds());
                throw failure;
            } catch (DuplicateKeyException concurrentInsert) {
                if (attempt >= 3) throw concurrentInsert;
            }
        }
    }
}
