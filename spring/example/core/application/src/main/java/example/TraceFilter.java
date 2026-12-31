package example;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Profile("observe")
class TraceFilter extends OncePerRequestFilter {
    private static final Pattern PARENT =
            Pattern.compile("00-(?!0{32})([a-f0-9]{32})-(?!0{16})([a-f0-9]{16})-[a-f0-9]{2}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var parent = PARENT.matcher(String.valueOf(request.getHeader("traceparent")));
        boolean valid = parent.matches();
        String trace = valid ? parent.group(1) : UUID.randomUUID().toString().replace("-", "");
        response.setHeader("X-Trace-Id", trace);
        long start = System.nanoTime();
        boolean complete = false;
        try {
            chain.doFilter(request, response);
            complete = true;
        } finally {
            LoggerFactory.getLogger(TraceFilter.class)
                    .atInfo()
                    .addKeyValue("trace.id", trace)
                    .addKeyValue("parent.id", valid ? parent.group(2) : "")
                    .addKeyValue(
                            "span.id",
                            UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                    .addKeyValue("http.response.status_code", complete ? response.getStatus() : 500)
                    .addKeyValue("event.duration", System.nanoTime() - start)
                    .log("HTTP request");
        }
    }
}
