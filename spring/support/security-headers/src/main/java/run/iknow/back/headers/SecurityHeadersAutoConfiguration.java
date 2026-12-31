package run.iknow.back.headers;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnClass(name = "jakarta.servlet.http.HttpFilter")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "iknow.security-headers.enabled", havingValue = "true")
public class SecurityHeadersAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(name = "iknowSecurityHeaders")
    HttpFilter iknowSecurityHeaders(org.springframework.core.env.Environment env) {
        return new HttpFilter() {
            private boolean enabled(String name) {
                return env.getProperty("iknow.security-headers." + name, Boolean.class, true);
            }

            @Override
            protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                if (enabled("nosniff")) response.setHeader("X-Content-Type-Options", "nosniff");
                if (enabled("frame")) response.setHeader("X-Frame-Options", "DENY");
                if (enabled("referrer")) response.setHeader("Referrer-Policy", "no-referrer");
                if (enabled("csp"))
                    response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
                if (request.isSecure() && enabled("hsts"))
                    response.setHeader("Strict-Transport-Security", "max-age=31536000");
                chain.doFilter(request, response);
            }
        };
    }
}
