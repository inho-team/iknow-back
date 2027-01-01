package run.iknow.back.headers;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.http.ZeroCopyHttpOutputMessage;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Adds each header only when neither the service nor Spring Security has set it by commit time. */
final class ReactiveSecurityHeadersFilter implements WebFilter, Ordered {
    private final Environment env;

    ReactiveSecurityHeadersFilter(Environment env) {
        this.env = env;
    }

    // Outside Spring Security, so that its 401 and 403 responses are covered.
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var original = exchange.getResponse();
        Runnable defaults = () -> addMissing(exchange);
        var response = original instanceof ZeroCopyHttpOutputMessage
                ? new ZeroCopyLastActionResponse(original, defaults)
                : new LastActionResponse(original, defaults);
        return chain.filter(exchange.mutate().response(response).build());
    }

    private void addMissing(ServerWebExchange exchange) {
        add(exchange, "nosniff", "X-Content-Type-Options", "nosniff");
        add(exchange, "frame", "X-Frame-Options", "DENY");
        add(exchange, "referrer", "Referrer-Policy", "no-referrer");
        add(exchange, "csp", "Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
        if ("https".equalsIgnoreCase(exchange.getRequest().getURI().getScheme())) {
            add(exchange, "hsts", "Strict-Transport-Security", "max-age=31536000");
        }
    }

    private void add(ServerWebExchange exchange, String option, String name, String value) {
        var headers = exchange.getResponse().getHeaders();
        if (!headers.containsHeader(name) && env.getProperty("iknow.security-headers." + option, Boolean.class, true)) {
            headers.set(name, value);
        }
    }

    /**
     * Commit actions run in registration order, and Spring Security registers its header writer after this
     * outer filter. Holding back the inner actions lets the defaults run after all of them.
     */
    private static class LastActionResponse extends ServerHttpResponseDecorator {
        private final List<Supplier<? extends Mono<Void>>> actions = new CopyOnWriteArrayList<>();

        LastActionResponse(ServerHttpResponse delegate, Runnable last) {
            super(delegate);
            delegate.beforeCommit(
                    () -> Flux.fromIterable(actions).concatMap(Supplier::get).then(Mono.fromRunnable(last)));
        }

        @Override
        public void beforeCommit(Supplier<? extends Mono<Void>> action) {
            actions.add(action);
        }
    }

    // Without this type Spring copies files through the heap instead of using sendfile.
    private static final class ZeroCopyLastActionResponse extends LastActionResponse
            implements ZeroCopyHttpOutputMessage {
        ZeroCopyLastActionResponse(ServerHttpResponse delegate, Runnable last) {
            super(delegate, last);
        }

        @Override
        public Mono<Void> writeWith(Path file, long position, long count) {
            return ((ZeroCopyHttpOutputMessage) getDelegate()).writeWith(file, position, count);
        }
    }
}
