package example.organization;

import example.shared.DomainError;
import example.shared.IdResponse;
import example.shared.OrganizationId;
import example.shared.WorkflowAccess;
import example.shared.WorkflowFailure;
import example.shared.WorkflowLimits;
import example.shared.WorkflowRequests;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/organizations")
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class OrganizationController {
    private final WorkflowLimits limits;
    private final WorkflowAccess access;
    private final OrganizationRepository organizations;

    OrganizationController(WorkflowLimits limits, WorkflowAccess access, OrganizationRepository organizations) {
        this.limits = limits;
        this.access = access;
        this.organizations = organizations;
    }

    @PostMapping
    ResponseEntity<IdResponse> create(@RequestHeader HttpHeaders headers, @RequestBody JsonNode body) {
        var user = access.user(headers);
        limits.take("org-write", user.value(), 10, 60);
        var name = new OrganizationName(WorkflowRequests.field(body, "name"));
        var id = OrganizationId.generate();
        if (!organizations.create(id, name, user)) throw WorkflowFailure.forbidden();
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(new IdResponse(id.value()));
    }

    @GetMapping
    ResponseEntity<List<OrganizationResponse>> list(@RequestHeader HttpHeaders headers) {
        var user = access.user(headers);
        limits.take("read", user.value(), 120, 60);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(organizations.list(user));
    }

    @RequestMapping(
            path = "/{org}/members/{name}",
            method = {RequestMethod.PUT, RequestMethod.DELETE})
    ResponseEntity<Void> change(
            @PathVariable("org") String org,
            @PathVariable("name") String name,
            @RequestHeader HttpHeaders headers,
            @RequestBody(required = false) @Nullable JsonNode body,
            jakarta.servlet.http.HttpServletRequest request) {
        var user = access.user(headers);
        limits.take("org-write", user.value(), 10, 60);
        boolean remove = request.getMethod().equals("DELETE");
        var role = remove ? null : WorkflowRequests.field(body, "role");
        if (!remove && !"editor".equals(role) && !"viewer".equals(role)) throw WorkflowFailure.invalid();
        return switch (organizations.change(new OrganizationId(org), user, name, role)) {
            case FORBIDDEN -> throw WorkflowFailure.forbidden();
            case UNKNOWN_ACCOUNT -> throw new WorkflowFailure(DomainError.NotFound.MEMBER_NOT_FOUND);
            case SELF -> throw new WorkflowFailure(DomainError.Conflict.ADMIN_ROLE_CONFLICT);
            case UPDATED -> ResponseEntity.noContent().build();
        };
    }
}
