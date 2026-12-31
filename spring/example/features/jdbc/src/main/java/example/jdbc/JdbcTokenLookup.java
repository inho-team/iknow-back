package example.jdbc;

import example.shared.TokenLookup;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcTokenLookup(JdbcTemplate db) implements TokenLookup {
    @Override
    public Optional<String> owner(String token) {
        return db
                .queryForList(
                        "SELECT owner_id FROM workflow_token WHERE token_hash=? AND expires_at>CURRENT_TIMESTAMP",
                        String.class,
                        Digests.digest(token))
                .stream()
                .findFirst();
    }
}
