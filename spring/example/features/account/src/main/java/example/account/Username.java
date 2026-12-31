package example.account;

import example.shared.WorkflowFailure;
import org.jspecify.annotations.Nullable;

public record Username(String value) {
    public Username(@Nullable String value) {
        if (value == null || !value.matches("[a-z0-9_-]{3,64}")) throw WorkflowFailure.invalid();
        this.value = value;
    }
}
