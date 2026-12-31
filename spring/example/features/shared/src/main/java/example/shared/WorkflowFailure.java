package example.shared;

import run.iknow.back.web.ApiException;

public final class WorkflowFailure extends ApiException {
    private static final long serialVersionUID = 1L;
    private final DomainError error;

    public WorkflowFailure(DomainError error) {
        super(error.status(), error.code(), error.detail());
        this.error = error;
    }

    public DomainError error() {
        return error;
    }

    public static WorkflowFailure unauthorized() {
        return new WorkflowFailure(DomainError.Access.UNAUTHORIZED);
    }

    public static WorkflowFailure forbidden() {
        return new WorkflowFailure(DomainError.Access.FORBIDDEN);
    }

    public static WorkflowFailure invalid() {
        return new WorkflowFailure(DomainError.Invalid.VALIDATION_FAILED);
    }
}
