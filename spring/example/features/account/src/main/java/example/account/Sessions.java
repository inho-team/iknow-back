package example.account;

import example.shared.Quota;
import example.shared.WorkflowAccess;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class Sessions {
    static final int LIFETIME_SECONDS = 3600;
    private final AccountRepository accounts;
    private final Quota quota;
    private final SecureRandom random = new SecureRandom();
    private final PasswordHashes hashes;

    Sessions(
            AccountRepository accounts,
            Quota quota,
            @Value("${example.workflows.pbkdf2-iterations:600000}") int iterations) {
        hashes = new PasswordHashes(iterations);
        this.accounts = accounts;
        this.quota = quota;
    }

    boolean register(Username username, Password password) {
        return accounts.register(username, hashes.encode(password));
    }

    Optional<String> login(Username username, Password password) {
        var account = accounts.find(username);
        var hash = account.map(AccountRepository.Account::passwordHash).orElse("");
        var result = hashes.verify(password, hash);
        quota.login(username.value(), result != PasswordHashes.Result.INVALID);
        if (result == PasswordHashes.Result.INVALID) return Optional.empty();
        var id = account.orElseThrow().id();
        if (result == PasswordHashes.Result.UPGRADE && !accounts.upgrade(id, hash, hashes.encode(password))) {
            // The credential changed concurrently. Never issue a session for a stale read.
            return Optional.empty();
        }
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        accounts.openSession(token, id, LIFETIME_SECONDS);
        return Optional.of(token);
    }

    void logout(HttpHeaders headers) {
        var token = WorkflowAccess.token(headers);
        if (token != null) accounts.revoke(token);
    }
}
