package example.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import run.iknow.back.web.ProblemDetailsHandler;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
public class WorkflowLimits {
    private final ObjectProvider<ProblemDetailsHandler> problems;
    private final Quota quota;
    private final String trustedBff;

    WorkflowLimits(ObjectProvider<ProblemDetailsHandler> problems, Quota quota, @Value("${example.workflows.trusted-bff:}") String trustedBff) {
        this.problems = problems;
        this.quota = quota;
        this.trustedBff = trustedBff;
    }

    @ExceptionHandler(WorkflowFailure.class)
    ResponseEntity<?> error(WorkflowFailure failure, WebRequest request) {
        var response = ResponseEntity.status(failure.status()).cacheControl(CacheControl.noStore());
        if (failure.status() == 401) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        if (failure.error() instanceof DomainError.RateLimited limited) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(limited.seconds()));
        }
        var handler = problems.getIfAvailable();
        if (handler == null) return response.build();
        var problem = handler.handleApiException(failure, request);
        return problem == null ? response.build() : response.headers(problem.getHeaders()).body(problem.getBody());
    }

    public String address(HttpServletRequest request) {
        String peer = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Workflow-Client-IP");
        if (!trustedBff.isBlank() && trustedBff.equals(peer) && forwarded != null
                && forwarded.matches("[a-fA-F0-9:.]{2,45}")) return forwarded;
        return peer;
    }

    public void take(String scope, String actor, int max, int seconds) {
        quota.take(scope, actor, max, seconds);
    }
}
