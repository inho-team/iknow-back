package example.account;

import example.shared.AccountId;
import java.util.Optional;

public interface AccountRepository {
    record Account(AccountId id, String passwordHash) {
        @Override
        public String toString() {
            return "Account[redacted]";
        }
    }

    boolean register(Username username, String passwordHash);

    Optional<Account> find(Username username);

    boolean upgrade(AccountId id, String previous, String replacement);

    void openSession(String token, AccountId owner, int seconds);

    void revoke(String token);
}
