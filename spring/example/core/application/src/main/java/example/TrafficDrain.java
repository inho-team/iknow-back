package example;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
record TrafficDrain(ApplicationContext application, @Value("${example.shutdown.drain-ms:1000}") int delay) {
    @EventListener
    public void closing(ContextClosedEvent event) {
        if (event.getApplicationContext() != application) return;
        AvailabilityChangeEvent.publish(application, ReadinessState.REFUSING_TRAFFIC);
        // Leave the HTTP connector up for a final readiness probe before graceful shutdown.
        try {
            Thread.sleep(Math.max(0, Math.min(delay, 10000)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
