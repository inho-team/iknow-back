package example.approval;

import static example.approval.Policy.*;

import example.shared.WorkflowAccess;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "example.approvals.enabled", havingValue = "true")
class ApprovalController {
    private final ApprovalService service;
    private final WorkflowAccess access;

    ApprovalController(ApprovalService service, WorkflowAccess access) {
        this.service = service;
        this.access = access;
    }

    private Actor actor(HttpHeaders h) {
        String user = access.user(h).value();
        String org = h.getFirst("X-Organization-Id");
        if (org == null || h.getOrEmpty("X-Organization-Id").size() != 1) throw missing();
        String trace = h.getFirst("X-Request-Id");
        if (trace == null || !trace.matches("[a-zA-Z0-9._-]{1,128}"))
            trace = UUID.randomUUID().toString();
        return service.actor(user, org, trace);
    }

    private static ResponseEntity.BodyBuilder response(int status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore());
    }

    private static ResponseEntity<?> item(int status, Map<String, Object> row) {
        return response(status).eTag("\"" + row.get("version") + "\"").body(row);
    }

    @ExceptionHandler(Failure.class)
    ResponseEntity<?> problem(Failure ex) {
        var body = ProblemDetail.forStatus(ex.status);
        body.setProperty("code", ex.getMessage());
        body.setDetail(ex.getMessage());
        if (ex.status == 409) body.setProperty("allowedTransitions", ex.allowed);
        return response(ex.status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @PostMapping("/approval-requests")
    ResponseEntity<?> create(@RequestHeader HttpHeaders h, @RequestBody Draft input) {
        return item(201, service.create(actor(h), key(h), input));
    }

    @GetMapping("/approval-requests/{id}")
    ResponseEntity<?> get(@RequestHeader HttpHeaders h, @PathVariable("id") UUID id) {
        return item(200, service.get(actor(h), id));
    }

    @PatchMapping("/approval-requests/{id}")
    ResponseEntity<?> edit(@RequestHeader HttpHeaders h, @PathVariable("id") UUID id, @RequestBody Draft input) {
        return item(200, service.update(actor(h), id, version(h), input, null));
    }

    @PostMapping("/approval-requests/{id}/transitions")
    ResponseEntity<?> change(@RequestHeader HttpHeaders h, @PathVariable("id") UUID id, @RequestBody Change input) {
        return item(200, service.update(actor(h), id, version(h), null, input));
    }

    @GetMapping("/approval-requests")
    ResponseEntity<?> list(@RequestHeader HttpHeaders h, @RequestParam Map<String, String> query) {
        return response(200).body(service.list(actor(h), query));
    }

    @GetMapping({"/approval-requests/{id}/audit", "/audit-events"})
    ResponseEntity<?> audit(
            @RequestHeader HttpHeaders h,
            @PathVariable(name = "id", required = false) UUID id,
            @RequestParam Map<String, String> query) {
        return response(200).body(service.audit(actor(h), id, query));
    }

    @PostMapping("/settlement-reports")
    ResponseEntity<?> report(@RequestHeader HttpHeaders h, @RequestBody Period period) {
        return response(202).body(service.report(actor(h), key(h), period));
    }

    @GetMapping("/settlement-reports/{id}")
    ResponseEntity<?> status(@RequestHeader HttpHeaders h, @PathVariable("id") UUID id) {
        return response(200).body(service.status(actor(h), id));
    }

    @GetMapping(value = "/settlement-reports/{id}/result", produces = "text/csv")
    ResponseEntity<StreamingResponseBody> result(@RequestHeader HttpHeaders h, @PathVariable("id") UUID id) {
        var actor = actor(h);
        service.ready(actor, id);
        return response(200)
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=settlement.csv")
                .body(out -> service.csv(actor, id, out));
    }

    @PostMapping("/approval-outbox/{id}/redrive")
    ResponseEntity<?> replay(@RequestHeader HttpHeaders h, @PathVariable("id") long id) {
        service.replay(actor(h), id);
        return response(204).build();
    }

    @GetMapping("/approval-members")
    ResponseEntity<?> members(
            @RequestHeader HttpHeaders h,
            @RequestParam(name = "cursor", defaultValue = "") String cursor,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return response(200).body(service.members(actor(h), cursor, limit));
    }

    @PutMapping("/approval-members/{account}")
    ResponseEntity<?> grant(
            @RequestHeader HttpHeaders h, @PathVariable("account") String account, @RequestBody Role role) {
        service.member(actor(h), account, java.util.Objects.requireNonNull(role));
        return response(204).build();
    }

    @DeleteMapping("/approval-members/{account}")
    ResponseEntity<?> revoke(@RequestHeader HttpHeaders h, @PathVariable("account") String account) {
        service.member(actor(h), account, null);
        return response(204).build();
    }
}
