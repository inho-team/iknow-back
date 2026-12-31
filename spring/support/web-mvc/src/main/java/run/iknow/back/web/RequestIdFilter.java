package run.iknow.back.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.util.ClassUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts a well-formed {@code X-Request-Id} from the caller or creates one, echoes it in the response,
 * and exposes it to logs as the {@code requestId} MDC key and to handlers as a request attribute.
 */
public class RequestIdFilter extends OncePerRequestFilter implements Ordered {
    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".requestId";
    public static final String MDC_KEY = "requestId";

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}");
    private static final boolean MDC_PRESENT =
            ClassUtils.isPresent("org.slf4j.MDC", RequestIdFilter.class.getClassLoader());

    private final boolean trustIncoming;

    public RequestIdFilter(boolean trustIncoming) {
        this.trustIncoming = trustIncoming;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var incoming = request.getHeader(HEADER);
        var requestId =
                trustIncoming && incoming != null && VALID.matcher(incoming).matches()
                        ? incoming
                        : UUID.randomUUID().toString();
        request.setAttribute(ATTRIBUTE, requestId);
        response.setHeader(HEADER, requestId);
        if (!MDC_PRESENT) {
            chain.doFilter(request, response);
            return;
        }
        var previous = org.slf4j.MDC.get(MDC_KEY);
        org.slf4j.MDC.put(MDC_KEY, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            if (previous == null) org.slf4j.MDC.remove(MDC_KEY);
            else org.slf4j.MDC.put(MDC_KEY, previous);
        }
    }
}
