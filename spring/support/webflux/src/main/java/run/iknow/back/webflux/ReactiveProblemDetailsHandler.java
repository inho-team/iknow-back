package run.iknow.back.webflux;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.server.ServerErrorException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;
import run.iknow.back.web.ApiException;

/**
 * Writes every WebFlux error as RFC 9457 {@code application/problem+json} with the same {@code code},
 * {@code errors} and {@code requestId} members as the Spring MVC module.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ReactiveProblemDetailsHandler extends ResponseEntityExceptionHandler {
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private static final Log log = LogFactory.getLog(ReactiveProblemDetailsHandler.class);

    @ExceptionHandler(ApiException.class)
    public Mono<ResponseEntity<Object>> handleApiException(ApiException ex, ServerWebExchange exchange) {
        return respond(ex, Problems.of(ex), exchange);
    }

    @ExceptionHandler(DataBufferLimitException.class)
    public Mono<ResponseEntity<Object>> handleBufferLimit(DataBufferLimitException ex, ServerWebExchange exchange) {
        return tooLarge(ex, exchange);
    }

    @ExceptionHandler(DecodingException.class)
    public Mono<ResponseEntity<Object>> handleDecoding(DecodingException ex, ServerWebExchange exchange) {
        if (exceedsBuffer(ex)) return tooLarge(ex, exchange);
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "요청 본문을 해석하지 못했습니다.");
        return respond(ex, problem, exchange);
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<Object>> handleUnexpected(Exception ex, ServerWebExchange exchange) {
        if (isHandledElsewhere(ex)) return Mono.error(ex);
        var request = exchange.getRequest();
        log.error(
                "[" + INTERNAL_ERROR + "] Unhandled exception for " + request.getMethod() + " "
                        + request.getPath().value() + " requestId="
                        + exchange.getAttribute(ReactiveRequestIdFilter.ATTRIBUTE),
                ex);
        var problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        problem.setProperty("code", INTERNAL_ERROR);
        return respond(ex, problem, exchange);
    }

    // Its reason describes server code, such as a handler signature, rather than the request.
    @Override
    protected Mono<ResponseEntity<Object>> handleServerErrorException(
            ServerErrorException ex, HttpHeaders headers, HttpStatusCode status, ServerWebExchange exchange) {
        return handleUnexpected(ex, exchange);
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleServerWebInputException(
            ServerWebInputException ex, HttpHeaders headers, HttpStatusCode status, ServerWebExchange exchange) {
        return exceedsBuffer(ex)
                ? tooLarge(ex, exchange)
                : super.handleServerWebInputException(ex, headers, status, exchange);
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleWebExchangeBindException(
            WebExchangeBindException ex, HttpHeaders headers, HttpStatusCode status, ServerWebExchange exchange) {
        var errors = new ArrayList<ProblemField>();
        for (var error : ex.getAllErrors()) {
            var field = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
            errors.add(fieldError(field, error));
        }
        return validationProblem(ex, errors, headers, status, exchange);
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            ServerWebExchange exchange) {
        var errors = new ArrayList<ProblemField>();
        for (var result : ex.getParameterValidationResults()) {
            var parameter = result.getMethodParameter();
            var name = parameter.getParameterName();
            for (var error : result.getResolvableErrors()) {
                errors.add(fieldError(name == null ? "arg" + parameter.getParameterIndex() : name, error));
            }
        }
        return validationProblem(ex, errors, headers, status, exchange);
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleExceptionInternal(
            Exception ex,
            @Nullable Object body,
            @Nullable HttpHeaders headers,
            HttpStatusCode status,
            ServerWebExchange exchange) {
        var protectedHeaders = new HttpHeaders();
        if (headers != null) protectedHeaders.putAll(headers);
        protectedHeaders.setCacheControl("no-store");
        return super.handleExceptionInternal(ex, body, protectedHeaders, status, exchange)
                .doOnNext(response -> {
                    if (response.getBody() instanceof ProblemDetail problem) {
                        Problems.complete(problem, status, exchange);
                    }
                });
    }

    private Mono<ResponseEntity<Object>> tooLarge(Exception ex, ServerWebExchange exchange) {
        return respond(ex, ProblemDetail.forStatus(413), exchange);
    }

    private Mono<ResponseEntity<Object>> respond(Exception ex, ProblemDetail problem, ServerWebExchange exchange) {
        return handleExceptionInternal(ex, problem, null, HttpStatusCode.valueOf(problem.getStatus()), exchange);
    }

    private Mono<ResponseEntity<Object>> validationProblem(
            Exception ex,
            List<ProblemField> errors,
            HttpHeaders headers,
            HttpStatusCode status,
            ServerWebExchange exchange) {
        var problem = ProblemDetail.forStatusAndDetail(status, "입력값을 확인해 주세요.");
        problem.setProperty("code", VALIDATION_FAILED);
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, exchange);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProblemField(String field, String code, @Nullable String message) {}

    private static ProblemField fieldError(String field, MessageSourceResolvable error) {
        var codes = error.getCodes();
        var code = codes == null || codes.length == 0 ? "INVALID" : codes[codes.length - 1];
        return new ProblemField(field, code, error.getDefaultMessage());
    }

    private static boolean exceedsBuffer(Throwable ex) {
        for (var cause = ex.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof DataBufferLimitException) return true;
        }
        return false;
    }

    // Spring Security and @ResponseStatus exceptions keep their own resolvers.
    private static boolean isHandledElsewhere(Exception ex) {
        return ex.getClass().getName().startsWith("org.springframework.security.")
                || AnnotatedElementUtils.hasAnnotation(ex.getClass(), ResponseStatus.class);
    }
}
