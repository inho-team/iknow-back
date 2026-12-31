package example.organization;

import example.shared.AccountId;
import example.shared.OrganizationAccess;
import example.shared.OrganizationId;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface OrganizationRepository extends OrganizationAccess {
    enum Change {
        UPDATED,
        FORBIDDEN,
        UNKNOWN_ACCOUNT,
        SELF
    }

    boolean create(OrganizationId id, OrganizationName name, AccountId user);

    List<OrganizationResponse> list(AccountId user);

    Change change(OrganizationId org, AccountId user, String name, @Nullable String role);
}
