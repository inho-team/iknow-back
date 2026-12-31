package example.jdbc;

import example.shared.Item;
import example.shared.Owner;
import example.shared.RequestKey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
public class JdbcItems {
    private static final RowMapper<Item> ROW = (rs, n) -> new Item(
            rs.getString("id"), rs.getString("original_value"), rs.getString("current_value"), rs.getLong("revision"));
    private final JdbcTemplate db;

    JdbcItems(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<Item> find(Owner owner, String kind, String id) {
        return db
                .query(
                        "SELECT * FROM workflow_item WHERE owner_id=? AND kind=? AND id=?",
                        ROW,
                        owner.storageKey(),
                        kind,
                        id)
                .stream()
                .findFirst();
    }

    public Item create(Owner owner, String kind, RequestKey key, String original) {
        var id = UUID.randomUUID().toString();
        var value = kind.equals("job") ? "queued" : original;
        try {
            db.update(
                    """
                    INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value)
                    VALUES (?,?,?,?,?,?)
                    """,
                    id,
                    owner.storageKey(),
                    kind,
                    key.value(),
                    original,
                    value);
            return new Item(id, original, value, 1);
        } catch (DuplicateKeyException collision) {
            // Read only after the failed auto-commit statement has rolled back on PostgreSQL.
            return db
                    .query(
                            "SELECT * FROM workflow_item WHERE owner_id=? AND kind=? AND request_key=?",
                            ROW,
                            owner.storageKey(),
                            kind,
                            key.value())
                    .stream()
                    .findFirst()
                    .orElseThrow(() -> collision);
        }
    }
}
