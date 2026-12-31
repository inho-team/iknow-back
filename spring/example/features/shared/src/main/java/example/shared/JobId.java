package example.shared;

public record JobId(String value) {
    public JobId {
        if (!WorkflowIds.valid(value)) {
            throw new WorkflowFailure(DomainError.NotFound.JOB_NOT_FOUND);
        }
    }

    public static JobId forResult(String value) {
        if (!WorkflowIds.valid(value)) throw new WorkflowFailure(DomainError.NotFound.REPORT_NOT_FOUND);
        return new JobId(value);
    }
}
