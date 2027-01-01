package run.iknow.back.headers;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.web.server.WebFilter;

@AutoConfiguration
@ConditionalOnClass(name = "org.springframework.web.reactive.DispatcherHandler")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(name = "iknow.security-headers.enabled", havingValue = "true")
public class ReactiveSecurityHeadersAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(name = "iknowSecurityHeaders")
    WebFilter iknowSecurityHeaders(Environment env) {
        return new ReactiveSecurityHeadersFilter(env);
    }
}
