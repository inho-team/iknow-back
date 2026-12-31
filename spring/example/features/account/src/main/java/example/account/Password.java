package example.account;

import example.shared.WorkflowFailure;
import org.jspecify.annotations.Nullable;

public record Password(String value) {
    public Password(@Nullable String value) {
        if (value == null || value.isBlank() || value.length() < 12 || value.length() > 256)
            throw WorkflowFailure.invalid();
        this.value = value;
    }

    @Override
    public String toString() {
        return "Password[redacted]";
    }
}
