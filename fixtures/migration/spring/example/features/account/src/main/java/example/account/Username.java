package example.account;

import example.shared.WorkflowFailure;

public record Username(String value) {
    public Username(@org.jspecify.annotations.Nullable String value) {
        if (value == null || !value.matches("[a-z0-9_-]{3,64}")) throw WorkflowFailure.invalid();
        this.value = value;
    }
}
