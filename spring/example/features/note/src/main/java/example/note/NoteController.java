package example.note;

import example.shared.DomainError;
import example.shared.NoteId;
import example.shared.WorkflowAccess;
import example.shared.WorkflowAccess.Operation;
import example.shared.WorkflowFailure;
import example.shared.WorkflowRequests;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/notes")
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class NoteController {
    private final WorkflowAccess access;
    private final NoteService notes;

    NoteController(WorkflowAccess access, NoteService notes) {
        this.access = access;
        this.notes = notes;
    }

    @PostMapping
    ResponseEntity<NoteResponse> create(@RequestHeader HttpHeaders headers, @RequestBody JsonNode body) {
        var owner = access.owner(headers, Operation.NOTE);
        var key = WorkflowRequests.key(headers);
        var title = new NoteTitle(WorkflowRequests.field(body, "title"));
        var item = notes.create(owner, key, title).orElse(null);
        if (item == null) throw new WorkflowFailure(DomainError.Conflict.IDEMPOTENCY_CONFLICT);
        return note(201, item.id(), item.original(), 1);
    }

    @GetMapping("/{id}")
    ResponseEntity<NoteResponse> read(@PathVariable("id") String id, @RequestHeader HttpHeaders headers) {
        var owner = access.owner(headers, Operation.READ);
        var item = notes.find(owner, new NoteId(id)).orElse(null);
        if (item == null) throw new WorkflowFailure(DomainError.NotFound.NOTE_NOT_FOUND);
        return note(200, id, item.value(), item.revision());
    }

    private static ResponseEntity<NoteResponse> note(int status, String id, String title, long revision) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .eTag("\"" + revision + "\"")
                .body(new NoteResponse(id, title));
    }

    @PatchMapping("/{id}")
    ResponseEntity<NoteResponse> edit(
            @PathVariable("id") String id, @RequestHeader HttpHeaders headers, @RequestBody JsonNode body) {
        var owner = access.owner(headers, Operation.NOTE);
        var revision = RevisionTag.read(headers);
        var title = new NoteTitle(WorkflowRequests.field(body, "title"));
        var noteId = new NoteId(id);
        var item = notes.edit(owner, noteId, revision, title).orElse(null);
        if (item == null) {
            if (notes.exists(owner, noteId)) throw new WorkflowFailure(DomainError.Precondition.REVISION_MISMATCH);
            throw new WorkflowFailure(DomainError.NotFound.NOTE_NOT_FOUND);
        }
        return note(200, id, item.value(), item.revision());
    }
}
