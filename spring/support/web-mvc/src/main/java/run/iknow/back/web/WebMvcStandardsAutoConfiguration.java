package run.iknow.back.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

// Runs before Boot's MVC configuration so Boot's ProblemDetailsExceptionHandler backs off.
@AutoConfiguration(beforeName = "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration")
@ConditionalOnClass(name = "org.springframework.web.servlet.DispatcherServlet")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class WebMvcStandardsAutoConfiguration {
    @Bean
    @ConditionalOnProperty(name = "iknow.json-limit.enabled", havingValue = "true")
    JsonLimitFilter iknowJsonLimitFilter(@Value("${iknow.json-limit.bytes:65536}") int bytes) {
        return new JsonLimitFilter(bytes);
    }

    @Bean
    @ConditionalOnProperty(name = "iknow.problem-details.enabled", havingValue = "true")
    @ConditionalOnMissingBean(ResponseEntityExceptionHandler.class)
    ProblemDetailsHandler iknowProblemDetailsHandler() {
        return new ProblemDetailsHandler();
    }

    @Bean
    @ConditionalOnProperty(name = "iknow.request-id.enabled", havingValue = "true")
    @ConditionalOnMissingBean(name = "iknowRequestIdFilter")
    RequestIdFilter iknowRequestIdFilter(@Value("${iknow.request-id.trust-incoming:true}") boolean trustIncoming) {
        return new RequestIdFilter(trustIncoming);
    }
}
