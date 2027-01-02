package example.shared;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.http.HttpHeaders;
import run.iknow.back.tenant.TenantScope.Access;
import run.iknow.back.web.ProblemDetailsHandler;

class TenantAccessTest {
    @Test
    void requiresOneOrganizationAndCurrentMembership() {
        var organization = OrganizationId.generate();
        var enabled = new AtomicBoolean(true);
        var access = access(Optional.of(
                (account, org, write) -> enabled.get() && account.value().equals("alice") && org.equals(organization)));
        var headers = new HttpHeaders();
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.READ));
        headers.setBearerAuth("x".repeat(32));
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.READ));
        headers.set("X-Organization-Id", OrganizationId.generate().value());
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.NOTE));
        headers.set("X-Organization-Id", organization.value());
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.REPORT));
        headers.set("X-Organization-Id", "1-1-1-1-1");
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.READ));
        headers.set("X-Organization-Id", organization.value());
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer " + "y".repeat(32));
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.NOTE));
        headers.setBearerAuth("x".repeat(32));
        var unavailable = access(Optional.empty());
        assertThrows(WorkflowFailure.class, () -> unavailable.tenant(headers, WorkflowAccess.Operation.READ));
        var read = access.tenant(headers, WorkflowAccess.Operation.READ);
        assertEquals(organization.value(), read.require(Access.READ));
        assertThrows(WorkflowFailure.class, () -> read.require(Access.WRITE));
        var writer = access.tenant(headers, WorkflowAccess.Operation.NOTE);
        assertEquals(organization.value(), writer.require(Access.WRITE));
        enabled.set(false);
        assertThrows(WorkflowFailure.class, () -> writer.require(Access.WRITE));
        enabled.set(true);
        headers.add("X-Organization-Id", organization.value());
        assertThrows(WorkflowFailure.class, () -> access.tenant(headers, WorkflowAccess.Operation.NOTE));
    }

    private static WorkflowAccess access(Optional<OrganizationAccess> organizations) {
        var problems = new DefaultListableBeanFactory().getBeanProvider(ProblemDetailsHandler.class);
        var quota = new Quota() {
            @Override
            public void take(String scope, String actor, int max, int seconds) {}

            @Override
            public void login(String username, boolean matched) {}
        };
        return new WorkflowAccess(
                token -> Optional.of("alice"), organizations, new WorkflowLimits(problems, quota, ""));
    }
}
