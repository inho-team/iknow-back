package example.accountjdbc;

import example.account.AccountRepository;
import example.account.Username;
import example.jdbc.Digests;
import example.shared.AccountId;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcAccounts(JdbcTemplate db) implements AccountRepository {
    @Override
    public boolean register(Username username, String passwordHash) {
        try {
            db.update(
                    "INSERT INTO workflow_account(id,username,password_hash) VALUES (?,?,?)",
                    UUID.randomUUID().toString(),
                    username.value(),
                    passwordHash);
            return true;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    @Override
    public Optional<Account> find(Username username) {
        return db
                .query(
                        "SELECT id,password_hash FROM workflow_account WHERE username=?",
                        (rs, n) -> new Account(new AccountId(rs.getString(1)), rs.getString(2)),
                        username.value())
                .stream()
                .findFirst();
    }

    @Override
    public boolean upgrade(AccountId id, String previous, String replacement) {
        return db.update(
                        "UPDATE workflow_account SET password_hash=? WHERE id=? AND password_hash=?",
                        replacement,
                        id.value(),
                        previous)
                == 1;
    }

    @Override
    public void openSession(String token, AccountId owner, int seconds) {
        db.update(
                "INSERT INTO workflow_token(token_hash,owner_id,expires_at) VALUES (?,?,?)",
                Digests.digest(token),
                owner.value(),
                OffsetDateTime.now(java.time.ZoneOffset.UTC).plusSeconds(seconds));
    }

    @Override
    public void revoke(String token) {
        db.update("DELETE FROM workflow_token WHERE token_hash=?", Digests.digest(token));
    }
}
