package example.shared;

public record NoteId(String value) {
    public NoteId {
        if (!WorkflowIds.valid(value)) {
            throw new WorkflowFailure(DomainError.NotFound.NOTE_NOT_FOUND);
        }
    }
}
