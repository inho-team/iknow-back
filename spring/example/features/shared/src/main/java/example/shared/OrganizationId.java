package example.shared;

import java.util.UUID;

public record OrganizationId(String value) {
    public OrganizationId {
        if (!WorkflowIds.valid(value)) {
            throw WorkflowFailure.forbidden();
        }
    }

    public static OrganizationId generate() {
        return new OrganizationId(UUID.randomUUID().toString());
    }
}
