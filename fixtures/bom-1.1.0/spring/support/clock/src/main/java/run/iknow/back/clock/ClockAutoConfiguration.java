package run.iknow.back.clock;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnProperty(name = "iknow.clock.enabled", havingValue = "true")
public class ClockAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock iknowClock(@Value("${iknow.clock.zone:Z}") ZoneId zone) {
        return Clock.system(zone);
    }
}
