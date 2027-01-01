package run.iknow.back.webflux;

import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import run.iknow.back.web.ApiException;

/**
 * Writes a problem response from code that runs before the handlers, such as a {@code WebFilter},
 * where {@link ReactiveProblemDetailsHandler} does not apply.
 */
public class ProblemResponseWriter {
    private final ServerResponse.Context context;

    public ProblemResponseWriter(ServerCodecConfigurer codecs) {
        context = new ServerResponse.Context() {
            @Override
            public List<HttpMessageWriter<?>> messageWriters() {
                return codecs.getWriters();
            }

            @Override
            public List<ViewResolver> viewResolvers() {
                return List.of();
            }
        };
    }

    public Mono<Void> write(ServerWebExchange exchange, ApiException failure) {
        if (exchange.getResponse().isCommitted()) return Mono.error(failure);
        var status = HttpStatusCode.valueOf(failure.status());
        var problem = Problems.of(failure);
        problem.setInstance(URI.create(exchange.getRequest().getPath().value()));
        Problems.complete(problem, status, exchange);
        return ServerResponse.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .cacheControl(CacheControl.noStore())
                .bodyValue(problem)
                .flatMap(response -> response.writeTo(exchange, context));
    }
}
