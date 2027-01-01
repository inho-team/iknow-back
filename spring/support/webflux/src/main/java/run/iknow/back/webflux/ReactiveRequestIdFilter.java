package run.iknow.back.webflux;

import io.micrometer.context.ContextRegistry;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Hooks;
import reactor.core.publisher.Mono;

/**
 * Accepts a well-formed {@code X-Request-Id} from the caller or creates one, echoes it in the response,
 * and exposes it as an exchange attribute and as the {@code requestId} Reactor Context and MDC key.
 * It runs outside Spring Security so that rejected requests carry the header too.
 */
public class ReactiveRequestIdFilter implements WebFilter, Ordered {
    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = ReactiveRequestIdFilter.class.getName() + ".requestId";
    /** Key of both the Reactor Context entry and the MDC entry. */
    public static final String CONTEXT_KEY = "requestId";

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}");

    private final boolean trustIncoming;

    public ReactiveRequestIdFilter(boolean trustIncoming) {
        this.trustIncoming = trustIncoming;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var incoming = exchange.getRequest().getHeaders().getFirst(HEADER);
        var requestId =
                trustIncoming && incoming != null && VALID.matcher(incoming).matches()
                        ? incoming
                        : UUID.randomUUID().toString();
        exchange.getAttributes().put(ATTRIBUTE, requestId);
        exchange.getResponse().getHeaders().set(HEADER, requestId);
        return chain.filter(exchange).contextWrite(context -> context.put(CONTEXT_KEY, requestId));
    }

    // Signals hop between threads, so Reactor restores the MDC entry from the Context around each operator.
    static void propagateToMdc() {
        ContextRegistry.getInstance()
                .registerThreadLocalAccessor(
                        CONTEXT_KEY,
                        () -> MDC.get(CONTEXT_KEY),
                        value -> MDC.put(CONTEXT_KEY, value),
                        () -> MDC.remove(CONTEXT_KEY));
        Hooks.enableAutomaticContextPropagation();
    }
}
