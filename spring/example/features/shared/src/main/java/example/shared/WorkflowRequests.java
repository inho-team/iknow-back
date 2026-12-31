package example.shared;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.JsonNode;

public final class WorkflowRequests {
    private WorkflowRequests() {}

    public static RequestKey key(HttpHeaders headers) {
        var key = headers.getFirst("Idempotency-Key");
        if (key == null || headers.getOrEmpty("Idempotency-Key").size() != 1) {
            throw new WorkflowFailure(DomainError.Invalid.INVALID_IDEMPOTENCY_KEY);
        }
        return new RequestKey(key);
    }

    public static String field(@Nullable JsonNode body, String name) {
        if (body == null || body.size() != 1 || !body.path(name).isString()) throw WorkflowFailure.invalid();
        return body.path(name).asString();
    }
}
