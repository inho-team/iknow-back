package run.iknow.back.web;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

final class JsonLimitFilter extends OncePerRequestFilter implements Ordered {
    private final int limit;

    JsonLimitFilter(int limit) {
        if (limit <= 0 || limit == Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid iknow.json-limit.bytes");
        this.limit = limit;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String type = request.getContentType();
        if (type == null) return true;
        String media = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return !media.equals("application/json") && !media.endsWith("+json");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        byte[] bytes = request.getContentLengthLong() > limit
                ? null
                : request.getInputStream().readNBytes(limit + 1);
        if (bytes == null || bytes.length > limit) {
            response.setStatus(413);
            response.setContentType("application/problem+json");
            response.setHeader("Cache-Control", "no-store");
            response.getWriter()
                    .write("{\"status\":413,\"title\":\"Content Too Large\",\"code\":\"PAYLOAD_TOO_LARGE\"}");
            return;
        }
        chain.doFilter(
                new HttpServletRequestWrapper(request) {
                    private final ByteArrayInputStream data = new ByteArrayInputStream(bytes);

                    @Override
                    public ServletInputStream getInputStream() {
                        return new ServletInputStream() {
                            @Override
                            public int read() {
                                return data.read();
                            }

                            @Override
                            public int read(byte[] b, int offset, int length) {
                                return data.read(b, offset, length);
                            }

                            @Override
                            public boolean isFinished() {
                                return data.available() == 0;
                            }

                            @Override
                            public boolean isReady() {
                                return true;
                            }

                            @Override
                            public void setReadListener(ReadListener listener) {
                                throw new IllegalStateException("JSON buffering requires blocking MVC reads");
                            }
                        };
                    }

                    @Override
                    public BufferedReader getReader() {
                        return new BufferedReader(new InputStreamReader(data, StandardCharsets.UTF_8));
                    }
                },
                response);
    }
}
