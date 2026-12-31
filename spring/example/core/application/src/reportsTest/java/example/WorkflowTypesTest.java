package example;

import static org.junit.jupiter.api.Assertions.*;

import example.account.Password;
import example.account.SessionResponse;
import example.account.Username;
import example.note.NoteTitle;
import example.note.RevisionTag;
import example.organization.OrganizationName;
import example.shared.*;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class WorkflowTypesTest {
    @Test
    void distinctOwnersAndRedaction() {
        for (var id : List.of("alice", "fixture", "sso:42")) {
            assertEquals(id, new Owner.Personal(new AccountId(id)).storageKey());
        }
        var org = OrganizationId.generate();
        assertEquals("org:" + org.value(), new Owner.Organization(org).storageKey());
        assertThrows(WorkflowFailure.class, () -> new AccountId("org:spoof"));
        var password = new Password("sample-credential");
        assertFalse(password.toString().contains(password.value()));
        assertFalse(new SessionResponse("private-token", 3600).toString().contains("private-token"));
    }

    @Test
    void rejectsInvalidInputs() {
        assertAll(
                () -> assertThrows(WorkflowFailure.class, () -> new Username("bad name")),
                () -> assertThrows(WorkflowFailure.class, () -> new Password("short")),
                () -> assertThrows(WorkflowFailure.class, () -> new OrganizationName(" ")),
                () -> assertThrows(WorkflowFailure.class, () -> new OrganizationId("invalid")),
                () -> assertThrows(WorkflowFailure.class, () -> new NoteId("1-2-3-4-5")),
                () -> assertThrows(WorkflowFailure.class, () -> new JobId("invalid")),
                () -> assertThrows(WorkflowFailure.class, () -> new NoteTitle(" ".repeat(5))),
                () -> assertThrows(WorkflowFailure.class, () -> new NoteTitle("a".repeat(256))),
                () -> assertThrows(WorkflowFailure.class, () -> new RequestKey("a".repeat(129))),
                () -> assertThrows(WorkflowFailure.class, () -> new RequestKey("one two")),
                () -> assertThrows(WorkflowFailure.class, () -> new RevisionTag(0)));
        var headers = new HttpHeaders();
        assertEquals(
                428,
                assertThrows(WorkflowFailure.class, () -> RevisionTag.read(headers))
                        .status());
        headers.set("If-Match", "W/\"1\"");
        assertEquals(
                "INVALID_IF_MATCH",
                assertThrows(WorkflowFailure.class, () -> RevisionTag.read(headers))
                        .code());
        headers.set("If-Match", "\"12\"");
        assertEquals(12, RevisionTag.read(headers).value());
    }

    @Test
    void mapsEveryFailureFamily() {
        check(400, "VALIDATION_FAILED", DomainError.Invalid.VALIDATION_FAILED);
        check(401, "UNAUTHORIZED", DomainError.Access.UNAUTHORIZED);
        check(403, "FORBIDDEN", DomainError.Access.FORBIDDEN);
        check(404, "NOTE_NOT_FOUND", DomainError.NotFound.NOTE_NOT_FOUND);
        check(409, "IDEMPOTENCY_CONFLICT", DomainError.Conflict.IDEMPOTENCY_CONFLICT);
        check(412, "REVISION_MISMATCH", DomainError.Precondition.REVISION_MISMATCH);
        check(428, "IF_MATCH_REQUIRED", DomainError.Precondition.IF_MATCH_REQUIRED);
        check(429, "RATE_LIMITED", new DomainError.RateLimited(1));
    }

    private static void check(int status, String code, DomainError error) {
        var failure = new WorkflowFailure(error);
        assertEquals(status, failure.status());
        assertEquals(code, failure.code());
        assertFalse(Objects.requireNonNull(failure.getMessage()).isBlank());
    }
}
