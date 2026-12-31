package example.shared;

/** External subjects such as alice and fixture are valid personal IDs. */
public record AccountId(String value) {
    public AccountId {
        if (value == null || value.isBlank() || value.startsWith("org:") || value.length() > 128) {
            throw WorkflowFailure.unauthorized();
        }
    }
}
