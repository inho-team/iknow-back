package example.shared;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
public class WorkflowAccess {
    private final TokenLookup tokens;
    private final Optional<OrganizationAccess> organizations;
    private final WorkflowLimits limits;

    public WorkflowAccess(TokenLookup tokens, Optional<OrganizationAccess> organizations, WorkflowLimits limits) {
        this.tokens = tokens;
        this.organizations = organizations;
        this.limits = limits;
    }

    public enum Operation {
        READ("read", 120),
        NOTE("notes", 60),
        REPORT("report-jobs", 5);

        final String scope;
        final int max;

        Operation(String scope, int max) {
            this.scope = scope;
            this.max = max;
        }
    }

    public Owner owner(HttpHeaders headers, Operation operation) {
        var user = user(headers);
        limits.take(operation.scope, user.value(), operation.max, 60);
        var org = headers.getFirst("X-Organization-Id");
        if (org == null) return new Owner.Personal(user);
        var id = new OrganizationId(org);
        if (headers.getOrEmpty("X-Organization-Id").size() != 1
                || organizations.isEmpty()
                || !organizations.get().allowed(user, id, operation != Operation.READ)) {
            throw WorkflowFailure.forbidden();
        }
        if (operation == Operation.REPORT) limits.take("org-jobs", org, 30, 60);
        return new Owner.Organization(id);
    }

    public AccountId user(HttpHeaders headers) {
        var token = token(headers);
        if (token == null) throw WorkflowFailure.unauthorized();
        return tokens.owner(token).map(AccountId::new).orElseThrow(WorkflowFailure::unauthorized);
    }

    public static @Nullable String token(HttpHeaders headers) {
        var value = headers.getFirst("Authorization");
        if (value == null
                || headers.getOrEmpty("Authorization").size() != 1
                || !value.matches("Bearer [a-zA-Z0-9._~-]{32,256}")) return null;
        return value.substring(7);
    }
}
