package example.jdbc;

import org.springframework.context.ApplicationContext;

public final class CleanupProbe {
    private CleanupProbe() {}

    public static void run(ApplicationContext context) {
        context.getBean(WorkflowCleanup.class).run();
    }
}
