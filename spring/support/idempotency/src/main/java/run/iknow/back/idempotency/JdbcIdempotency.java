package run.iknow.back.idempotency;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import run.iknow.back.idempotency.IdempotencyResult.Status;

/** Uses the caller's transaction and a unique key in iknow_idempotency. */
public final class JdbcIdempotency {
    private static final String MATCH = " WHERE scope_id=? AND operation_name=? AND request_key=?";

    private JdbcIdempotency() {}

    @FunctionalInterface
    public interface Work {
        String run() throws SQLException;
    }

    /**
     * Run the database write once per scoped key. Use the same READ COMMITTED transaction for all
     * writes. The caller must roll back on any exception and publish the result only after commit.
     * Supply stable, canonical bytes for all inputs that affect the result.
     */
    public static IdempotencyResult execute(Connection connection, IdempotencyKey key, byte[] request, Work work)
            throws SQLException {
        Objects.requireNonNull(work);
        if (connection.getAutoCommit()
                || connection.getTransactionIsolation() != Connection.TRANSACTION_READ_COMMITTED) {
            throw new IllegalStateException("Idempotency requires a READ COMMITTED transaction");
        }
        String hash = digest(request);
        var prior = lookup(connection, key, hash);
        if (prior.isPresent()) {
            return prior.orElseThrow();
        }
        var savepoint = connection.setSavepoint();
        try {
            claim(connection, key, hash);
        } catch (SQLException failure) {
            if (!"23505".equals(failure.getSQLState())) {
                throw failure;
            }
            // PostgreSQL requires rollback of the failed insert before reading the winning row.
            connection.rollback(savepoint);
            connection.releaseSavepoint(savepoint);
            return lookup(connection, key, hash).orElseThrow(() -> failure);
        }
        connection.releaseSavepoint(savepoint);
        var result = new IdempotencyResult(Status.CREATED, Optional.of(work.run()));
        try (var statement = connection.prepareStatement(
                "UPDATE iknow_idempotency SET result_ref=?" + MATCH + " AND result_ref IS NULL")) {
            statement.setString(1, result.reference().orElseThrow());
            bind(statement, 2, key);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Could not complete the idempotency record");
            }
        }
        return result;
    }

    private static void claim(Connection connection, IdempotencyKey key, String hash) throws SQLException {
        try (var statement = connection.prepareStatement(
                """
                INSERT INTO iknow_idempotency(scope_id, operation_name, request_key, request_hash)
                VALUES (?,?,?,?)
                """)) {
            bind(statement, 1, key);
            statement.setString(4, hash);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Could not claim the idempotency key");
            }
        }
    }

    private static Optional<IdempotencyResult> lookup(Connection connection, IdempotencyKey key, String hash)
            throws SQLException {
        try (var statement =
                connection.prepareStatement("SELECT request_hash, result_ref FROM iknow_idempotency" + MATCH)) {
            bind(statement, 1, key);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                String reference = rows.getString(2);
                if (reference == null) {
                    throw new SQLException("Incomplete idempotency record");
                }
                return Optional.of(
                        hash.equals(rows.getString(1))
                                ? new IdempotencyResult(Status.REPLAYED, Optional.of(reference))
                                : new IdempotencyResult(Status.CONFLICT, Optional.empty()));
            }
        }
    }

    private static void bind(PreparedStatement statement, int first, IdempotencyKey key) throws SQLException {
        statement.setString(first, key.scope());
        statement.setString(first + 1, key.operation());
        statement.setString(first + 2, key.key());
    }

    private static String digest(byte[] request) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(request));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
