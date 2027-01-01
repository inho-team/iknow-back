package run.iknow.back.webflux;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import run.iknow.back.web.ApiException;

/**
 * Writes the 401 and 403 responses of a {@code SecurityWebFilterChain} as problem details.
 * The service registers it on its own chain; the exception message never reaches the response.
 */
public class ProblemSecurityHandler implements ServerAuthenticationEntryPoint, ServerAccessDeniedHandler {
    private final ProblemResponseWriter writer;

    public ProblemSecurityHandler(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
        return Mono.defer(() -> writer.write(exchange, new ApiException(401, "UNAUTHORIZED", "인증이 필요합니다.", ex)));
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException denied) {
        return Mono.defer(() -> writer.write(exchange, new ApiException(403, "FORBIDDEN", "접근 권한이 없습니다.", denied)));
    }
}
