package example.report;

import example.shared.DomainError;
import example.shared.IdResponse;
import example.shared.JobId;
import example.shared.NoteId;
import example.shared.WorkflowAccess.Operation;
import example.shared.WorkflowAccess;
import example.shared.WorkflowFailure;
import example.shared.WorkflowRequests;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/report-jobs")
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class ReportController {
    private final WorkflowAccess access;
    private final ReportService reports;

    ReportController(WorkflowAccess access, ReportService reports) {
        this.access = access;
        this.reports = reports;
    }

    @PostMapping
    ResponseEntity<IdResponse> create(@RequestHeader HttpHeaders headers, @RequestBody JsonNode body) {
        var owner = access.owner(headers, Operation.REPORT);
        var key = WorkflowRequests.key(headers);
        var value = WorkflowRequests.field(body, "reportId");
        if (value.isBlank() || value.length() > 255) throw WorkflowFailure.invalid();
        var item = reports.submit(owner, key, new NoteId(value)).orElse(null);
        if (item == null) throw new WorkflowFailure(DomainError.NotFound.NOTE_NOT_FOUND);
        if (!item.original().equals(value)) throw new WorkflowFailure(DomainError.Conflict.IDEMPOTENCY_CONFLICT);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(new IdResponse(item.id()));
    }

    @GetMapping("/{id}")
    ResponseEntity<JobResponse> read(@PathVariable("id") String id, @RequestHeader HttpHeaders headers) {
        var owner = access.owner(headers, Operation.READ);
        var item = reports.find(owner, new JobId(id)).orElse(null);
        if (item == null) throw new WorkflowFailure(DomainError.NotFound.JOB_NOT_FOUND);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new JobResponse(item.id(), item.value()));
    }

    @GetMapping("/{id}/result")
    ResponseEntity<ReportResponse> report(@PathVariable("id") String id, @RequestHeader HttpHeaders headers) {
        var owner = access.owner(headers, Operation.READ);
        var result = reports.result(owner, JobId.forResult(id)).orElse(null);
        if (result == null) throw new WorkflowFailure(DomainError.NotFound.REPORT_NOT_FOUND);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
