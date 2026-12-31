package example.shared;

public record RequestKey(String value) {
    public RequestKey {
        if (value == null || !value.matches("[a-zA-Z0-9_-]{1,128}")) {
            throw new WorkflowFailure(DomainError.Invalid.INVALID_IDEMPOTENCY_KEY);
        }
    }
}
