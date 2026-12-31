package example.jdbc;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

@Component
public class WorkflowMetrics {
    interface Sink {
        void count(String name, String tag, String value, int number);
    }

    @Component
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    static class MicrometerSink implements Sink {
        private final ObjectProvider<MeterRegistry> registries;

        MicrometerSink(ObjectProvider<MeterRegistry> registries) {
            this.registries = registries;
        }

        @Override
        public void count(String name, String tag, String value, int number) {
            registries.ifUnique(registry -> registry.counter(name, tag, value).increment(number));
        }
    }

    private final Sink sink;

    WorkflowMetrics(ObjectProvider<Sink> sinks) {
        sink = sinks.getIfAvailable(() -> (name, tag, value, number) -> {});
    }

    void rejected(String scope) {
        sink.count("iknow.rate_limit.rejected", "scope", scope, 1);
    }

    public void job(String result) {
        sink.count("iknow.report.jobs", "result", result, 1);
    }

    void deleted(String kind, int number) {
        sink.count("iknow.cleanup.deleted", "kind", kind, number);
    }
}
