package example.note;

import example.shared.WorkflowFailure;

public record NoteTitle(String value) {
    public NoteTitle {
        if (value == null || value.isBlank() || value.length() > 255) throw WorkflowFailure.invalid();
    }
}
