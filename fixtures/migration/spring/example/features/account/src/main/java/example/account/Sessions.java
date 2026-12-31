package example.account;

import example.shared.Quota;
import example.shared.WorkflowAccess;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class Sessions {
    static final int LIFETIME_SECONDS = 3600;
    private final AccountRepository accounts;
    private final Quota quota;
    private final SecureRandom random = new SecureRandom();
    private final Pbkdf2PasswordEncoder encoder = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private final String dummy = encoder.encode(UUID.randomUUID().toString());

    Sessions(AccountRepository accounts, Quota quota) {
        this.accounts = accounts;
        this.quota = quota;
    }

    boolean register(Username username, Password password) {
        return accounts.register(username, encoder.encode(password.value()));
    }

    Optional<String> login(Username username, Password password) {
        var account = accounts.find(username);
        var hash = account.map(AccountRepository.Account::passwordHash).orElse(dummy);
        boolean matched = encoder.matches(password.value(), hash) && account.isPresent();
        quota.login(username.value(), matched);
        if (!matched) return Optional.empty();
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        accounts.openSession(token, account.orElseThrow().id(), LIFETIME_SECONDS);
        return Optional.of(token);
    }

    void logout(HttpHeaders headers) {
        var token = WorkflowAccess.token(headers);
        if (token != null) accounts.revoke(token);
    }
}
