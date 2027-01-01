package run.iknow.back.webflux;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.server.ServerWebExchange;
import run.iknow.back.web.ApiException;

final class Problems {
    private Problems() {}

    static ProblemDetail of(ApiException ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(ex.status()), ex.getMessage());
        problem.setProperty("code", ex.code());
        return problem;
    }

    static void complete(ProblemDetail problem, HttpStatusCode status, ServerWebExchange exchange) {
        var properties = problem.getProperties();
        if (properties == null || !properties.containsKey("code")) problem.setProperty("code", defaultCode(status));
        // The contract requires a title, which Spring omits for statuses it does not know.
        if (problem.getTitle() == null) problem.setTitle("HTTP " + status.value());
        if (status.value() == 413 && problem.getDetail() == null) problem.setDetail("요청 본문이 너무 큽니다.");
        if (exchange.getAttribute(ReactiveRequestIdFilter.ATTRIBUTE) instanceof String id) {
            problem.setProperty("requestId", id);
        }
    }

    private static String defaultCode(HttpStatusCode status) {
        // Spring renamed the 413 constant; the published code stays the one the servlet JSON limit uses.
        if (status.value() == 413) return "PAYLOAD_TOO_LARGE";
        var known = HttpStatus.resolve(status.value());
        return known == null ? "HTTP_" + status.value() : known.name();
    }
}
