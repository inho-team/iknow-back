package example;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.jspecify.annotations.Nullable;
import org.springframework.web.context.request.RequestContextHolder;

/** Test-only driver. Count executions on request threads or an explicitly selected cleanup thread. */
public final class CountingDriver implements Driver {
    private static final AtomicInteger executions = new AtomicInteger();
    private static volatile @Nullable Thread cleanup;

    static void start() {
        executions.set(0);
    }

    static void cleanup(Runnable batch) {
        start();
        cleanup = Thread.currentThread();
        try {
            batch.run();
        } finally {
            cleanup = null;
        }
        budget("cleanup", 6);
    }

    static void budget(String name, int limit) {
        int count = executions.get();
        System.out.println("SQL " + name + "=" + count);
        assertTrue(count > 0 && count <= limit, name + " SQL=" + count + " limit=" + limit);
    }

    private static <T> T wrap(Class<T> type, T target) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (target instanceof Statement
                    && method.getName().startsWith("execute")
                    && (Thread.currentThread() == cleanup || RequestContextHolder.getRequestAttributes() != null)) {
                executions.incrementAndGet();
            }
            try {
                Object value = method.invoke(target, args);
                if (value instanceof CallableStatement s) return wrap(CallableStatement.class, s);
                if (value instanceof PreparedStatement s) return wrap(PreparedStatement.class, s);
                if (value instanceof Statement s) return wrap(Statement.class, s);
                return value;
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }));
    }

    @Override
    public Connection connect(String url, Properties info) throws SQLException {
        return wrap(Connection.class, DriverManager.getConnection(url, info));
    }

    @Override
    public boolean acceptsURL(String url) {
        return url.startsWith("jdbc:");
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 1;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() {
        return Logger.getGlobal();
    }
}
