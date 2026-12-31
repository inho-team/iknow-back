package example.account;

import example.shared.WorkflowFailure;

public record Password(String value) {
    public Password(@org.jspecify.annotations.Nullable String value) {
        if (value == null || value.isBlank() || value.length() < 12 || value.length() > 256) throw WorkflowFailure.invalid();
        this.value = value;
    }
    @Override public String toString() { return "Password[redacted]"; }
}
