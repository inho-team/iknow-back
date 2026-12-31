package example.organization;

import example.shared.WorkflowFailure;

public record OrganizationName(String value) {
    public OrganizationName {
        if (value == null || value.isBlank() || value.length() > 100) throw WorkflowFailure.invalid();
    }
}
