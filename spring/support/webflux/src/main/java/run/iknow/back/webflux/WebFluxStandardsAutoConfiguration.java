package run.iknow.back.webflux;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler;

// Runs before Boot's WebFlux configuration so Boot's ProblemDetailsExceptionHandler backs off.
@AutoConfiguration(beforeName = "org.springframework.boot.webflux.autoconfigure.WebFluxAutoConfiguration")
@ConditionalOnClass(name = "org.springframework.web.reactive.DispatcherHandler")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
public class WebFluxStandardsAutoConfiguration {
    @Bean
    @ConditionalOnProperty(name = "iknow.request-id.enabled", havingValue = "true")
    @ConditionalOnMissingBean(name = "iknowRequestIdFilter")
    ReactiveRequestIdFilter iknowRequestIdFilter(
            @Value("${iknow.request-id.trust-incoming:true}") boolean trustIncoming,
            @Value("${spring.reactor.context-propagation:auto}") String propagation) {
        if (propagation.equalsIgnoreCase("auto")) ReactiveRequestIdFilter.propagateToMdc();
        return new ReactiveRequestIdFilter(trustIncoming);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "iknow.problem-details.enabled", havingValue = "true")
    static class ProblemDetailsConfiguration {
        @Bean
        @ConditionalOnMissingBean(ResponseEntityExceptionHandler.class)
        ReactiveProblemDetailsHandler iknowProblemDetailsHandler() {
            return new ReactiveProblemDetailsHandler();
        }

        @Bean
        @ConditionalOnMissingBean
        ProblemResponseWriter iknowProblemResponseWriter(ServerCodecConfigurer codecs) {
            return new ProblemResponseWriter(codecs);
        }

        @Configuration(proxyBeanMethods = false)
        @ConditionalOnClass(name = "org.springframework.security.web.server.ServerAuthenticationEntryPoint")
        static class SecurityConfiguration {
            @Bean
            @ConditionalOnMissingBean
            ProblemSecurityHandler iknowProblemSecurityHandler(ProblemResponseWriter writer) {
                return new ProblemSecurityHandler(writer);
            }
        }
    }
}
