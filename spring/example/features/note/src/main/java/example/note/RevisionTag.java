package example.note;

import example.shared.DomainError;
import example.shared.WorkflowFailure;
import org.springframework.http.HttpHeaders;

public record RevisionTag(long value) {
    public RevisionTag {
        if (value < 1 || value > 999_999_999_999_999_999L) {
            throw new WorkflowFailure(DomainError.Invalid.INVALID_IF_MATCH);
        }
    }

    public static RevisionTag read(HttpHeaders headers) {
        var tag = headers.getFirst("If-Match");
        if (tag == null) throw new WorkflowFailure(DomainError.Precondition.IF_MATCH_REQUIRED);
        if (headers.getOrEmpty("If-Match").size() != 1 || !tag.matches("\"[1-9][0-9]{0,17}\"")) {
            throw new WorkflowFailure(DomainError.Invalid.INVALID_IF_MATCH);
        }
        return new RevisionTag(Long.parseLong(tag.substring(1, tag.length() - 1)));
    }
}
