package run.iknow.back.web;

import java.util.ArrayList;
import java.util.List;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Writes every error as RFC 9457 {@code application/problem+json} with a stable {@code code},
 * field {@code errors} for validation failures and the {@code requestId} when the request ID filter runs.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ProblemDetailsHandler extends ResponseEntityExceptionHandler {
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private static final Log log = LogFactory.getLog(ProblemDetailsHandler.class);

    @ExceptionHandler(ApiException.class)
    public @Nullable ResponseEntity<Object> handleApiException(ApiException ex, WebRequest request) {
        var status = HttpStatusCode.valueOf(ex.status());
        var problem = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problem.setProperty("code", ex.code());
        return handleExceptionInternal(ex, problem, new HttpHeaders(), status, request);
    }

    @ExceptionHandler(Exception.class)
    public @Nullable ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) throws Exception {
        if (isHandledElsewhere(ex)) throw ex;
        log.error(
                "[" + INTERNAL_ERROR + "] Unhandled exception for " + describe(request) + " requestId="
                        + request.getAttribute(RequestIdFilter.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST),
                ex);
        var status = HttpStatus.INTERNAL_SERVER_ERROR;
        var problem = ProblemDetail.forStatusAndDetail(status, "요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        problem.setProperty("code", INTERNAL_ERROR);
        return handleExceptionInternal(ex, problem, new HttpHeaders(), status, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = new ArrayList<ProblemField>();
        for (var error : ex.getBindingResult().getAllErrors()) {
            var field = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
            errors.add(fieldError(field, error));
        }
        return validationProblem(ex, errors, headers, status, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = new ArrayList<ProblemField>();
        for (var result : ex.getParameterValidationResults()) {
            var name = result.getMethodParameter().getParameterName();
            for (var error : result.getResolvableErrors()) {
                errors.add(fieldError(
                        name == null ? "arg" + result.getMethodParameter().getParameterIndex() : name, error));
            }
        }
        return validationProblem(ex, errors, headers, status, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        var protectedHeaders = new HttpHeaders();
        protectedHeaders.putAll(headers);
        protectedHeaders.setCacheControl("no-store");
        var response = super.handleExceptionInternal(ex, body, protectedHeaders, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            var properties = problem.getProperties();
            if (properties == null || !properties.containsKey("code")) {
                var known = HttpStatus.resolve(statusCode.value());
                problem.setProperty("code", known == null ? "HTTP_" + statusCode.value() : known.name());
            }
            var requestId = request.getAttribute(RequestIdFilter.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            if (requestId instanceof String id) problem.setProperty("requestId", id);
        }
        return response;
    }

    private @Nullable ResponseEntity<Object> validationProblem(
            Exception ex, List<ProblemField> errors, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(status, "입력값을 확인해 주세요.");
        problem.setProperty("code", VALIDATION_FAILED);
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ProblemField(String field, String code, @Nullable String message) {}

    private static ProblemField fieldError(String field, MessageSourceResolvable error) {
        var codes = error.getCodes();
        var code = codes == null || codes.length == 0 ? "INVALID" : codes[codes.length - 1];
        var message = error.getDefaultMessage();
        return new ProblemField(field, code, message);
    }

    // Spring Security and @ResponseStatus exceptions keep their own resolvers.
    private static boolean isHandledElsewhere(Exception ex) {
        return ex.getClass().getName().startsWith("org.springframework.security.")
                || AnnotatedElementUtils.hasAnnotation(ex.getClass(), ResponseStatus.class);
    }

    private static String describe(WebRequest request) {
        if (request instanceof ServletWebRequest servlet) {
            var http = servlet.getRequest();
            return http.getMethod() + " " + http.getRequestURI();
        }
        return "request";
    }
}
