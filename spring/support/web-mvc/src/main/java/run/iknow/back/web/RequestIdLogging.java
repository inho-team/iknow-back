package run.iknow.back.web;

import java.util.Map;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.logging.LoggingApplicationListener;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.MapPropertySource;

public final class RequestIdLogging implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {
    @Override
    public int getOrder() {
        return LoggingApplicationListener.DEFAULT_ORDER - 1;
    }

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        var env = event.getEnvironment();
        String key = "logging.pattern.correlation";
        if (env.getProperty("iknow.request-id.enabled", Boolean.class, false)
                && env.getProperty(key, "").isBlank()) {
            env.getPropertySources()
                    .addFirst(
                            new MapPropertySource("iknowRequestLogging", Map.of(key, "[requestId=%X{requestId:-}] ")));
        }
    }
}
